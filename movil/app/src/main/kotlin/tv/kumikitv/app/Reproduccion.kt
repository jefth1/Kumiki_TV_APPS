package tv.kumikitv.app

import android.app.Application
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.media3.cast.CastPlayer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.cast.DefaultMediaItemConverter
import androidx.media3.cast.MediaItemConverter
import androidx.media3.cast.RemoteCastPlayer
import com.google.android.gms.cast.HlsSegmentFormat
import com.google.android.gms.cast.HlsVideoSegmentFormat
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaQueueItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import tv.kumikitv.app.datos.Elemento
import tv.kumikitv.app.datos.ErrorProveedor
import tv.kumikitv.app.datos.Historial
import tv.kumikitv.app.datos.Proveedor
import tv.kumikitv.app.datos.Tipo
import tv.kumikitv.app.ui.Transmision

/**
 * Lo que se está viendo, aparte de la pantalla del reproductor: así, al salir de ella,
 * lo que va en la TV sigue, y una serie avanza de capítulo sin cortar la transmisión.
 *
 * Hay dos: una para películas y series, que puede pasar a la TV, y otra para canales, que siempre
 * se ve en el celular ([conTv] en falso). Así, abrir un canal no interrumpe la película de la TV.
 */
@OptIn(UnstableApi::class)
class Reproduccion(private val app: Application, private val conTv: Boolean, private val escucha: Escucha) {
    interface Escucha {
        /** Cada pocos segundos, al pausar, al cambiar de capítulo y al salir. Tiempos en milisegundos. */
        fun alAvanzar(elemento: Elemento, posicion: Long, duracion: Long, siguiente: Elemento?) = Unit
        /** Empezó a verse de verdad (no solo se pidió). */
        fun alSonar(elemento: Elemento) = Unit
        /** Terminó lo último de la fila. */
        fun alTerminar() = Unit
        /** Datos completos de algo que la TV ya estaba reproduciendo cuando se abrió la app. */
        fun buscar(clave: String): Elemento? = null
    }

    var jugador by mutableStateOf<Player?>(null)
        private set
    private var local: ExoPlayer? = null

    /** Lo que suena ahora (cambia solo al pasar al siguiente capítulo). */
    var actual by mutableStateOf<Elemento?>(null)
        private set
    /** Nombre de la TV, o null si se ve en el celular. */
    var enTv by mutableStateOf<String?>(null)
        private set
    var fallo by mutableStateOf<PlaybackException?>(null)
        private set
    /** Explicación breve cuando la TV no pudo abrir algo y se regresó al celular. */
    var avisoTv by mutableStateOf<String?>(null)
    var datos by mutableStateOf(SIN_DATOS)
        private set
    var reproduciendo by mutableStateOf(false)
        private set
    var haySiguiente by mutableStateOf(false)
        private set

    /** Verdadero mientras la pantalla del video está abierta. */
    var enPantalla = false

    private var porId = emptyMap<String, Elemento>()
    /** La fila completa (por ejemplo, el resto de la serie). Al reproductor se le dan pocos a la vez. */
    private var cola = emptyList<Elemento>()
    private var cargados = 0
    private var formatosVivo = emptyList<String>()
    private var intentoVivo = 0
    private var proveedor: Proveedor? = null

    private val oyente = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            val p = jugador ?: return
            val elemento = actual
            // En vivo: si el formato preferido falla, se prueba el otro antes de mostrar un error.
            if (elemento?.tipo == Tipo.VIVO && intentoVivo < formatosVivo.lastIndex) {
                intentoVivo++
                item(elemento, formatosVivo[intentoVivo])?.let {
                    p.setMediaItem(it)
                    p.prepare()
                    p.playWhenReady = true
                }
            } else {
                fallo = error
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            if (!tracks.isEmpty) datos = describir(tracks)
        }

        // Al cambiar de capítulo llega antes que onMediaItemTransition: aquí aún se sabe dónde iba el anterior.
        override fun onPositionDiscontinuity(antes: Player.PositionInfo, ahora: Player.PositionInfo, razon: Int) {
            val anterior = antes.mediaItem?.mediaId ?: return
            if (anterior == ahora.mediaItem?.mediaId) return
            val e = porId[anterior] ?: return
            val fin = razon == Player.DISCONTINUITY_REASON_AUTO_TRANSITION
            escucha.alAvanzar(e, if (fin) maxOf(antes.positionMs, duracion) else antes.positionMs, duracion, siguienteDe(e))
            duracion = 0
        }

        override fun onPlaybackStateChanged(estado: Int) {
            if (estado != Player.STATE_ENDED) return
            val p = jugador ?: return
            anotar()
            // Un canal que se corta no «termina», y un archivo roto puede acabarse sin haber avanzado:
            // en esos casos la pantalla se queda para que el cliente vea qué pasó.
            val completo = duracion > 0 && p.currentPosition >= duracion * Historial.FINAL
            if (actual?.tipo != Tipo.VIVO && completo && !p.hasNextMediaItem()) principal.post { escucha.alTerminar() }
        }

        override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
            actual = item?.mediaId?.let(porId::get) ?: item?.let(::desdeItem) ?: actual
            datos = SIN_DATOS
            completar()
            actualizar()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            reproduciendo = isPlaying
            principal.removeCallbacks(reloj)
            if (isPlaying) {
                actual?.let(escucha::alSonar)
                principal.postDelayed(reloj, CADA_MS)
            } else anotar()
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            if (actual == null) actual = jugador?.currentMediaItem?.let(::desdeItem)
            actualizar()
        }

        override fun onDeviceInfoChanged(info: DeviceInfo) {
            val remoto = info.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE
            val antes = enTv
            enTv = if (remoto) Transmision.nombreTv(app) ?: "la TV" else null
            if (remoto) vigilarTv()
            // Se dejó de transmitir con el video cerrado: que no empiece a sonar en el celular.
            if (antes != null && !remoto && !enPantalla) {
                jugador?.pause()
                android.os.Handler(android.os.Looper.getMainLooper()).post { if (!enPantalla) liberar() }
            }
        }
    }

    private val principal = android.os.Handler(android.os.Looper.getMainLooper())

    /** Última duración conocida de lo que se ve: al cambiar de capítulo el reproductor ya la olvidó. */
    private var duracion = 0L

    private val reloj = object : Runnable {
        override fun run() {
            anotar()
            principal.postDelayed(this, CADA_MS)
        }
    }

    /** Guarda por dónde va. */
    private fun anotar() {
        val p = jugador ?: return
        val e = actual ?: return
        if (e.tipo == Tipo.VIVO || p.currentMediaItem?.mediaId != e.clave) return
        p.duration.takeIf { it != C.TIME_UNSET && it > 0 }?.let { duracion = it }
        escucha.alAvanzar(e, p.currentPosition, duracion, siguienteDe(e))
    }

    private fun siguienteDe(e: Elemento): Elemento? =
        cola.indexOfFirst { it.clave == e.clave }.takeIf { it >= 0 }?.let { cola.getOrNull(it + 1) }

    private var vigilado: com.google.android.gms.cast.framework.media.RemoteMediaClient? = null

    /** Lo que la TV responde cuando no puede abrir algo (sin direcciones: llevan la contraseña). */
    private fun vigilarTv() {
        val cliente = Transmision.cliente(app) ?: return
        if (cliente === vigilado) return
        vigilado = cliente
        cliente.registerCallback(object : com.google.android.gms.cast.framework.media.RemoteMediaClient.Callback() {
            override fun onMediaError(error: com.google.android.gms.cast.MediaError) {
                android.util.Log.w("kumikiTV-tv", "error tipo=${error.type} codigo=${error.detailedErrorCode} motivo=${error.reason}")
            }
            override fun onStatusUpdated() {
                val estado = cliente.mediaStatus ?: return
                if (estado.playerState != com.google.android.gms.cast.MediaStatus.PLAYER_STATE_IDLE ||
                    estado.idleReason != com.google.android.gms.cast.MediaStatus.IDLE_REASON_ERROR) return
                // La TV no pudo abrirlo: se deja de transmitir y sigue en el celular, con una explicación.
                avisoTv = if (actual?.tipo == Tipo.VIVO) NO_VIVO_EN_TV else "La TV no pudo abrir este video. Sigue en el celular."
                Transmision.desconectar(app)
            }
        })
    }

    private fun itemDe(e: Elemento) = item(e, if (e.tipo == Tipo.VIVO) formatosVivo[0] else e.extension)

    /** Cuando falta poco para el último cargado, se agregan los siguientes de la fila. */
    private fun completar() {
        val p = jugador ?: return
        if (cargados >= cola.size || p.mediaItemCount - p.currentMediaItemIndex > 2) return
        val nuevos = cola.subList(cargados, minOf(cola.size, cargados + VENTANA - 2))
        cargados += nuevos.size
        p.addMediaItems(nuevos.mapNotNull(::itemDe))
    }

    init {
        // La TV pudo seguir con algo de kumikiTV aunque la app se haya cerrado: al reconectar se retoma el control.
        if (conTv) Transmision.alConectar(app) { reconectar() }
    }

    /** Al conectar, la TV tarda unos segundos en decir qué reproduce: se pregunta hasta por 10 s. */
    fun reconectar(intentos: Int = 20) {
        if (!conTv || jugador != null) return
        if (Transmision.tvConVideo(app)) {
            crear()
        } else if (intentos > 0) {
            principal.postDelayed({ reconectar(intentos - 1) }, 500)
        }
    }

    /** Lo mínimo para mostrar y controlar algo que se empezó en otra sesión de la app. */
    private fun desdeItem(item: MediaItem): Elemento? {
        escucha.buscar(item.mediaId)?.let { return it }
        val partes = item.mediaId.split(":", limit = 2).takeIf { it.size == 2 } ?: return null
        val tipo = Tipo.entries.firstOrNull { it.ruta == partes[0] } ?: return null
        val episodio = partes[1].startsWith("e")
        val titulo = item.mediaMetadata.title?.toString().orEmpty()
        val marca = Regex("T(\\d+) E(\\d+)$").find(titulo)
        return Elemento(
            tipo, partes[1].removePrefix("e"),
            if (episodio) item.mediaMetadata.subtitle?.toString().orEmpty() else titulo, "", "",
            episodio = episodio, serie = titulo.substringBefore(" · "),
            temporada = marca?.groupValues?.get(1)?.toIntOrNull() ?: 0,
            capitulo = marca?.groupValues?.get(2)?.toIntOrNull() ?: 0,
        )
    }

    private fun actualizar() {
        haySiguiente = jugador?.hasNextMediaItem() == true
    }

    /** Empieza [lista] en [inicio], a los [desde] milisegundos. Si ya se está transmitiendo, va directo a la TV. */
    fun reproducir(lista: List<Elemento>, inicio: Int, origen: Proveedor, formatoVivo: String, desde: Long = 0) {
        anotar()
        proveedor = origen
        duracion = 0
        val p = jugador ?: crear()
        val elegido = lista[inicio]
        formatosVivo = listOf(formatoVivo, "ts", "m3u8").distinct()
        intentoVivo = 0
        fallo = null
        datos = SIN_DATOS
        porId = lista.associateBy { it.clave }
        // Chromecast rechaza en silencio los mensajes grandes (~64 KB): se mandan pocos capítulos
        // y se agregan más conforme avanza.
        cola = lista.drop(inicio)
        cargados = minOf(cola.size, VENTANA)
        val items = cola.take(cargados).mapNotNull(::itemDe)
        actual = elegido
        p.setMediaItems(items, 0, if (desde > 0) desde else C.TIME_UNSET)
        p.prepare()
        p.playWhenReady = true
        actualizar()
    }

    /** Agrega a la fila los capítulos que siguen, sin interrumpir el que ya se está viendo. */
    fun continuarCon(siguientes: List<Elemento>) {
        if (jugador == null || siguientes.isEmpty()) return
        porId = porId + siguientes.associateBy { it.clave }
        cola = cola + siguientes
        completar()
        actualizar()
    }

    fun reintentar() {
        val p = jugador ?: return
        intentoVivo = 0
        fallo = null
        p.prepare()
        p.playWhenReady = true
    }

    fun siguiente() {
        jugador?.takeIf { it.hasNextMediaItem() }?.seekToNextMediaItem()
    }

    fun alternarPausa() {
        val p = jugador ?: return
        if (p.isPlaying) p.pause() else p.play()
    }

    /** Se cerró la pantalla del video: si va en la TV sigue; si no, se libera todo. */
    fun salirDePantalla() {
        enPantalla = false
        if (enTv == null) liberar()
    }

    /** Detiene lo que va en la TV y desconecta. */
    fun detener() {
        Transmision.desconectar(app)
        liberar()
    }

    fun liberar() {
        anotar()
        principal.removeCallbacks(reloj)
        jugador?.let {
            it.removeListener(oyente)
            it.release()
        }
        if (local !== jugador) local?.release()
        jugador = null
        local = null
        actual = null
        enTv = null
        fallo = null
        reproduciendo = false
        haySiguiente = false
        porId = emptyMap()
        cola = emptyList()
        cargados = 0
        duracion = 0
    }

    private fun crear(): Player {
        val red = DefaultHttpDataSource.Factory()
            .setUserAgent(Proveedor.AGENTE)
            .setAllowCrossProtocolRedirects(true)
        val decodificadores = DefaultRenderersFactory(app)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)
        // Empieza a reproducir con 1 s guardado (antes 2.5 s): los canales abren más rápido.
        val memoria = DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 50_000, 1_000, 2_000).build()
        val exo = ExoPlayer.Builder(app, decodificadores)
            .setMediaSourceFactory(DefaultMediaSourceFactory(red))
            .setLoadControl(memoria)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
        // Con servicios de Google pasa solo del celular a la TV y de regreso, en el mismo punto.
        val p: Player = if (conTv && Transmision.disponible(app)) CastPlayer.Builder(app)
            .setLocalPlayer(exo)
            .setRemotePlayer(RemoteCastPlayer.Builder(app).setMediaItemConverter(ParaLaTv()).build())
            .build() else exo
        p.addListener(oyente)
        local = exo
        jugador = p
        enTv = if (p.deviceInfo.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE) Transmision.nombreTv(app) ?: "la TV" else null
        return p
    }

    private fun item(e: Elemento, extension: String): MediaItem? {
        val direccion = try {
            proveedor?.direccion(e, extension)
        } catch (_: ErrorProveedor) {
            null
        } ?: return null
        return MediaItem.Builder()
            .setMediaId(e.clave)
            .setUri(direccion)
            .setMimeType(tipoMime(extension))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(e.tituloCompleto)
                    .setSubtitle(if (e.episodio) e.nombre else null)
                    .setArtworkUri(e.imagen.takeIf { it.isNotEmpty() }?.toUri())
                    .build(),
            )
            .build()
    }

    companion object {
        const val SIN_DATOS = "Todavía sin datos del video."
        const val VENTANA = 5
        private const val CADA_MS = 5_000L
        const val NO_VIVO_EN_TV = "Los canales en vivo todavía no se pueden ver en la TV: el servidor no lo permite. " +
            "Las películas y las series sí."

        // La TV necesita saber el formato; si no se conoce, se prueba como MP4.
        fun tipoMime(extension: String): String = when (extension.lowercase()) {
            "m3u8" -> MimeTypes.APPLICATION_M3U8
            "ts" -> MimeTypes.VIDEO_MP2T
            "mkv" -> MimeTypes.VIDEO_MATROSKA
            "webm" -> MimeTypes.VIDEO_WEBM
            "avi" -> "video/x-msvideo"
            else -> MimeTypes.VIDEO_MP4
        }

        fun describir(pistas: Tracks): String = pistas.groups
            .filter { it.type == C.TRACK_TYPE_VIDEO || it.type == C.TRACK_TYPE_AUDIO }
            .flatMap { grupo ->
                (0 until grupo.length).map { i ->
                    val f = grupo.getTrackFormat(i)
                    val clase = if (grupo.type == C.TRACK_TYPE_VIDEO) "Video" else "Audio"
                    val detalle = if (grupo.type == C.TRACK_TYPE_VIDEO) {
                        if (f.width != Format.NO_VALUE) " ${f.width}x${f.height}" else ""
                    } else {
                        (if (f.channelCount == 1) " 1 canal" else if (f.channelCount != Format.NO_VALUE) " ${f.channelCount} canales" else "") +
                            f.language?.let { " ($it)" }.orEmpty()
                    }
                    val marca = if (!grupo.isTrackSupported(i)) " · NO compatible"
                    else if (grupo.isTrackSelected(i)) " · en uso" else ""
                    "$clase: ${f.sampleMimeType ?: "?"} ${f.codecs.orEmpty()}$detalle$marca"
                }
            }
            .joinToString("\n").ifEmpty { "El archivo no indica qué formato usa." }
    }
}

/**
 * El Chromecast no abre canales en «.ts»: en la TV los canales van por HLS («.m3u8»)
 * y marcados como en vivo. En el celular se siguen viendo igual.
 */
private class ParaLaTv : MediaItemConverter {
    private val base = DefaultMediaItemConverter()

    override fun toMediaQueueItem(item: MediaItem): MediaQueueItem {
        val cola = base.toMediaQueueItem(item)
        if (!item.mediaId.startsWith("${Tipo.VIVO.ruta}:")) return cola
        val info = cola.media ?: return cola
        val hls = { url: String? -> url?.let { Regex("\\.[A-Za-z0-9]{1,5}$").replace(it, "") + ".m3u8" } }
        info.writer.apply {
            setContentUrl(hls(info.contentUrl ?: info.contentId))
            hls(info.contentId)?.let(::setContentId)
            setContentType(MimeTypes.APPLICATION_M3U8)
            setStreamType(MediaInfo.STREAM_TYPE_LIVE)
            setStreamDuration(MediaInfo.UNKNOWN_DURATION)
            setHlsSegmentFormat(HlsSegmentFormat.TS)
            setHlsVideoSegmentFormat(HlsVideoSegmentFormat.MPEG2_TS)
        }
        return cola
    }

    override fun toMediaItem(item: MediaQueueItem): MediaItem = base.toMediaItem(item)
}
