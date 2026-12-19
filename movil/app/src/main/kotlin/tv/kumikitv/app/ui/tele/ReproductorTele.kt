package tv.kumikitv.app.ui.tele

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import java.util.Locale
import kotlinx.coroutines.delay
import tv.kumikitv.app.Modelo
import tv.kumikitv.app.datos.Elemento
import tv.kumikitv.app.datos.Tipo
import tv.kumikitv.app.ui.*

/** 3725000 → «1:02:05». */
internal fun tiempo(ms: Long): String {
    val s = maxOf(0, ms) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(Locale.US, s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(Locale.US, s / 60, s % 60)
}

/** Cuánto salta cada toque: al dejar presionado el botón va acelerando. */
internal fun salto(repeticiones: Int) = when {
    repeticiones < 8 -> 10_000L
    repeticiones < 25 -> 30_000L
    else -> 60_000L
}

private val numeros = listOf(Key.Zero, Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine)
private val numerosAparte = listOf(Key.NumPad0, Key.NumPad1, Key.NumPad2, Key.NumPad3, Key.NumPad4, Key.NumPad5, Key.NumPad6, Key.NumPad7, Key.NumPad8, Key.NumPad9)

/**
 * Canales: arriba/abajo o CH+/CH− cambian de canal y los números van directo a uno. OK muestra qué canal es
 * y, otra vez, abre audio y subtítulos: muchos controles no traen botón de Menú.
 * Películas y series: izquierda/derecha adelantan o atrasan y OK pausa. «Abajo» o Menú abre las opciones.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun ReproductorTele(modelo: Modelo, inicial: Elemento) {
    val r = modelo.reproductorDe(inicial)
    val jugador = r.jugador ?: return
    val vivo = inicial.tipo == Tipo.VIVO
    // Al cambiar de canal se muestra de inmediato el nuevo, aunque el video todavía no llegue.
    val elemento = if (vivo) inicial else r.actual ?: inicial
    val control = remember { FocusRequester() }
    var actividad by remember { mutableIntStateOf(0) }
    var visible by remember { mutableStateOf(true) }
    var opciones by remember { mutableStateOf(false) }
    var digitos by remember { mutableStateOf("") }
    var avisoNumero by remember { mutableStateOf<String?>(null) }
    /** Punto al que va el salto, antes de pedirlo al servidor: así se puede dejar presionado el botón. */
    var destino by remember { mutableStateOf<Long?>(null) }
    var posicion by remember { mutableLongStateOf(0) }
    var duracion by remember { mutableLongStateOf(0) }
    val mostrar: () -> Unit = { visible = true; actividad += 1 }

    LifecycleStartEffect(jugador) { onStopOrDispose { jugador.pause() } }
    BackHandler(onBack = modelo::cerrarVideo)
    BackHandler(opciones) { opciones = false }
    LaunchedEffect(opciones) { if (!opciones) { withFrameNanos { }; control.enfocar() } }
    LaunchedEffect(elemento.clave) { mostrar() }
    LaunchedEffect(actividad, r.reproduciendo) { if (r.reproduciendo) { delay(4_500); visible = false } }
    LaunchedEffect(jugador, visible) {
        while (visible) {
            posicion = jugador.currentPosition
            duracion = jugador.duration.takeIf { it != C.TIME_UNSET } ?: 0
            delay(500)
        }
    }
    LaunchedEffect(destino) { destino?.let { delay(400); jugador.seekTo(it); posicion = it; destino = null } }
    LaunchedEffect(digitos) {
        if (digitos.isEmpty()) return@LaunchedEffect
        delay(1_600)
        if (!modelo.irACanal(digitos)) avisoNumero = "No hay canal $digitos"
        digitos = ""
    }
    LaunchedEffect(avisoNumero) { if (avisoNumero != null) { delay(2_500); avisoNumero = null } }

    fun saltar(sentido: Int, repeticiones: Int) {
        if (vivo || jugador.duration <= 0) return
        destino = ((destino ?: jugador.currentPosition) + sentido * salto(repeticiones)).coerceIn(0, jugador.duration - 1_000)
        mostrar()
    }

    fun tecla(evento: KeyEvent): Boolean {
        if (opciones) return false
        val repetida = evento.nativeKeyEvent.repeatCount
        val bajada = evento.type == KeyEventType.KeyDown
        val numero = numeros.indexOf(evento.key).takeIf { it >= 0 } ?: numerosAparte.indexOf(evento.key)
        val accion: (() -> Unit)? = when (evento.key) {
            Key.DirectionUp, Key.ChannelUp -> if (vivo) ({ modelo.cambiarCanal(1) }) else mostrar
            Key.DirectionDown, Key.ChannelDown -> if (vivo) ({ modelo.cambiarCanal(-1) }) else ({ opciones = true })
            Key.DirectionLeft, Key.MediaRewind -> if (vivo) mostrar else ({ saltar(-1, repetida) })
            Key.DirectionRight, Key.MediaFastForward -> if (vivo) mostrar else ({ saltar(1, repetida) })
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause -> ({
                val yaVisible = visible
                mostrar()
                if (repetida == 0) when {
                    r.fallo != null -> r.reintentar()
                    !vivo -> r.alternarPausa()
                    yaVisible -> opciones = true
                }
            })
            Key.MediaPlay -> ({ jugador.play(); mostrar() })
            Key.MediaPause, Key.MediaStop -> ({ jugador.pause(); mostrar() })
            Key.MediaNext -> if (vivo) ({ modelo.cambiarCanal(1) }) else r::siguiente
            Key.MediaPrevious -> if (vivo) ({ modelo.cambiarCanal(-1) }) else ({ jugador.seekTo(0); mostrar() })
            Key.Menu, Key.Info -> ({ opciones = true })
            else -> if (vivo && numero >= 0) ({ if (repetida == 0) digitos = (digitos + numero).takeLast(5) }) else null
        }
        if (bajada) accion?.invoke()
        return accion != null
    }

    Box(Modifier.fillMaxSize().background(Color.Black).focusRequester(control).onPreviewKeyEvent(::tecla).focusable(enabled = !opciones)) {
        AndroidView(
            factory = { PlayerView(it).apply { useController = false; isFocusable = false; keepScreenOn = true } },
            modifier = Modifier.fillMaxSize(),
            update = { it.player = jugador; it.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING); it.setErrorMessageProvider { android.util.Pair(0, "") } },
            onRelease = { it.player = null },
        )
        r.fallo?.let { ErrorVideo(elemento, explicar(it, elemento, "esta tele")) }
        if ((visible || destino != null) && r.fallo == null && !opciones) {
            BandaVideo(elemento, r.reproduciendo, destino ?: posicion, duracion, destino != null, Modifier.align(Alignment.BottomStart))
        }
        (digitos.ifEmpty { avisoNumero })?.let {
            Column(Modifier.align(Alignment.TopEnd).padding(horizontal = MARGEN, vertical = MARGEN_ALTO)
                .background(Tinta.superficie, MaterialTheme.shapes.medium).padding(horizontal = 22.dp, vertical = 12.dp)) {
                Rotulo("CANAL")
                Text(it, fontFamily = GeistMono, fontSize = 32.sp, lineHeight = 40.sp)
            }
        }
        if (opciones) Opciones(jugador, r.haySiguiente, Modifier.align(Alignment.CenterEnd), siguiente = { opciones = false; r.siguiente() }) { opciones = false }
    }
}

@Composable
internal fun ErrorVideo(elemento: Elemento, mensaje: String) {
    Box(Modifier.fillMaxSize().background(Tinta.fondo)) {
        Paisaje(Modifier.matchParentSize())
        Column(Modifier.align(Alignment.CenterStart).padding(start = MARGEN).width(465.dp)
            .background(Tinta.fondo.copy(.94f), MaterialTheme.shapes.medium).padding(24.dp),
            Arrangement.spacedBy(14.dp)) {
            Icono(elemento.tipo.icono, Modifier.size(32.dp), Tinta.lila)
            Text(elemento.tituloCompleto, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(mensaje)
            if (elemento.tipo == Tipo.VIVO) Text("Con arriba o abajo puedes cambiar de canal.", color = Tinta.suave)
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Ayuda("OK", "Reintentar")
                Ayuda("Atrás", "Salir")
            }
        }
    }
}

@Composable
private fun Ayuda(tecla: String, accion: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(tecla, Modifier.background(Tinta.realce, MaterialTheme.shapes.small).padding(horizontal = 10.dp, vertical = 3.dp),
            color = Tinta.lila, style = MaterialTheme.typography.titleMedium)
        Text(accion)
    }
}

@Composable
internal fun BandaVideo(
    elemento: Elemento, reproduciendo: Boolean, aqui: Long, duracion: Long, saltando: Boolean, modifier: Modifier,
) {
    val vivo = elemento.tipo == Tipo.VIVO
    Column(modifier.fillMaxWidth().background(Brush.verticalGradient(
        0f to Color.Transparent, .35f to Tinta.fondo.copy(.87f), 1f to Tinta.fondo))
        .padding(start = MARGEN, end = MARGEN, top = 92.dp, bottom = MARGEN_ALTO), Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (vivo) {
                Arte(elemento, Modifier.size(88.dp, 62.dp))
                if (elemento.numero.isNotEmpty()) Text(elemento.numero, color = Tinta.lila, fontFamily = GeistMono, fontSize = 30.sp)
            } else Icono(if (reproduciendo) Simbolo.Pausa else Simbolo.Play, Modifier.size(28.dp), Tinta.lila)
            Column(Modifier.weight(1f)) {
                if (vivo) Rotulo("EN VIVO")
                Text(elemento.tituloCompleto, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (elemento.episodio) Text(elemento.nombre, color = Tinta.suave, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!vivo && duracion > 0) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Text(tiempo(aqui), color = if (saltando) Tinta.fondo else Tinta.papel, fontFamily = GeistMono,
                    modifier = Modifier.background(if (saltando) Tinta.papel else Color.Transparent, MaterialTheme.shapes.small)
                        .padding(horizontal = 8.dp, vertical = 4.dp))
                Box(Modifier.weight(1f).height(7.dp).background(Tinta.filete, CircleShape)) {
                    Spacer(Modifier.fillMaxHeight().fillMaxWidth((aqui.toFloat() / duracion).coerceIn(0f, 1f)).background(Tinta.lila, CircleShape))
                }
                Text(tiempo(duracion), color = Tinta.suave, fontFamily = GeistMono)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            if (vivo) Ayuda("Arriba o abajo", "Cambiar de canal")
            else {
                Ayuda("OK", if (reproduciendo) "Pausar" else "Reanudar")
                Ayuda("Izquierda o derecha", "Retroceder o adelantar")
            }
            Ayuda(if (vivo) "OK" else "Abajo", "Audio y subtítulos")
        }
    }
}

internal class Pista(val nombre: String, val activa: Boolean, val elegir: () -> Unit)

private fun pistas(jugador: Player, tipo: Int): List<Pista> = jugador.currentTracks.groups
    .filter { it.type == tipo && it.isSupported }.mapIndexed { i, grupo ->
        val formato = grupo.getTrackFormat(0)
        val idioma = formato.language?.takeIf { it != "und" }?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.forLanguageTag("es-MX")) }
        Pista(listOfNotNull(idioma, formato.label).distinct().joinToString(" · ").ifBlank { "Opción ${i + 1}" }.replaceFirstChar { it.uppercase() }, grupo.isSelected) {
            jugador.trackSelectionParameters = jugador.trackSelectionParameters.buildUpon().setTrackTypeDisabled(tipo, false)
                .setOverrideForType(TrackSelectionOverride(grupo.mediaTrackGroup, 0)).build()
        }
    }

@Composable
private fun Opciones(jugador: Player, haySiguiente: Boolean, modifier: Modifier, siguiente: () -> Unit, cerrar: () -> Unit) {
    val audios = remember { pistas(jugador, C.TRACK_TYPE_AUDIO) }
    val subtitulos = remember {
        val hay = pistas(jugador, C.TRACK_TYPE_TEXT)
        if (hay.isEmpty()) hay else listOf(Pista("Sin subtítulos", hay.none { it.activa }) {
            jugador.trackSelectionParameters = jugador.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        }) + hay
    }
    PanelPistas(audios, subtitulos, haySiguiente, modifier, siguiente, cerrar)
}

@Composable
internal fun PanelPistas(
    audios: List<Pista>, subtitulos: List<Pista>, haySiguiente: Boolean, modifier: Modifier,
    siguiente: () -> Unit, cerrar: () -> Unit,
) {
    val primero = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; primero.enfocar() }
    LazyColumn(modifier.width(370.dp).fillMaxHeight().background(Tinta.superficie)
        .padding(start = 22.dp, end = MARGEN, top = MARGEN_ALTO, bottom = MARGEN_ALTO)
        .focusRestorer(primero).focusGroup(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        item("cerrar") { BotonTele("Volver al video", Simbolo.Volver, Modifier.fillMaxWidth().focusRequester(primero), alPulsar = cerrar) }
        if (haySiguiente) item("siguiente") { BotonTele("Siguiente capítulo", Simbolo.Siguiente, Modifier.fillMaxWidth(), alPulsar = siguiente) }
        for ((titulo, lista) in listOf("Audio" to audios, "Subtítulos" to subtitulos)) {
            item(titulo) { Text(titulo, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleLarge) }
            if (lista.isEmpty()) item { Text("Sin opciones disponibles", color = Tinta.suave) }
            items(lista) { BotonTele(it.nombre, if (it.activa) Simbolo.Listo else null, Modifier.fillMaxWidth(), it.activa) { it.elegir(); cerrar() } }
        }
    }
}
