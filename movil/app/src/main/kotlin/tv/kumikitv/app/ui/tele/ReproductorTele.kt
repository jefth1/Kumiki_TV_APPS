package tv.kumikitv.app.ui.tele

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import tv.kumikitv.app.Modelo
import tv.kumikitv.app.datos.Elemento
import tv.kumikitv.app.datos.Tipo
import tv.kumikitv.app.ui.*
import java.util.Locale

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
 * Canales: arriba/abajo o CH+/CH− cambian de canal y los números van directo a uno.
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
                if (repetida == 0) { if (r.fallo != null) r.reintentar() else if (!vivo) r.alternarPausa() }
                mostrar()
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

    Box(Modifier.fillMaxSize().background(Color.Black).focusRequester(control).onPreviewKeyEvent(::tecla).focusable()) {
        AndroidView(
            factory = { PlayerView(it).apply { useController = false; isFocusable = false; keepScreenOn = true } },
            modifier = Modifier.fillMaxSize(),
            update = { it.player = jugador; it.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING); it.setErrorMessageProvider { android.util.Pair(0, "") } },
            onRelease = { it.player = null },
        )
        r.fallo?.let { error ->
            Column(Modifier.fillMaxSize().background(Tinta.fondo).padding(MARGEN), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Icono(elemento.tipo.icono, Modifier.size(40.dp), Tinta.lila)
                Text(elemento.tituloCompleto, style = MaterialTheme.typography.titleLarge)
                Text(explicar(error, elemento, "esta tele"), textAlign = TextAlign.Center)
                Text(if (vivo) "OK para reintentar  ·  Arriba o abajo para cambiar de canal" else "OK para reintentar  ·  Atrás para salir", color = Tinta.suave)
            }
        }
        if (visible && r.fallo == null || destino != null) Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Tinta.fondo.copy(.95f))))
            .padding(start = MARGEN, end = MARGEN, top = 60.dp, bottom = MARGEN_ALTO), Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (vivo) Text(elemento.numero, color = Tinta.lila, fontFamily = GeistMono, fontSize = 26.sp)
                else Icono(if (r.reproduciendo) Simbolo.Pausa else Simbolo.Play, Modifier.size(26.dp), Tinta.lila)
                Column {
                    Text(elemento.tituloCompleto, style = MaterialTheme.typography.titleLarge)
                    if (elemento.episodio) Text(elemento.nombre, color = Tinta.suave)
                }
            }
            if (!vivo && duracion > 0) {
                val aqui = destino ?: posicion
                Box(Modifier.fillMaxWidth().height(5.dp).background(Tinta.suave.copy(.35f))) {
                    Spacer(Modifier.fillMaxHeight().fillMaxWidth((aqui.toFloat() / duracion).coerceIn(0f, 1f)).background(Tinta.lila))
                }
                Text("${tiempo(aqui)}  ·  ${tiempo(duracion)}", color = Tinta.suave, fontFamily = GeistMono)
            }
            Text(if (vivo) "Arriba y abajo: cambiar de canal  ·  Menú: audio y subtítulos" else "Abajo: audio, subtítulos y más", color = Tinta.suave, style = MaterialTheme.typography.bodySmall)
        }
        (digitos.ifEmpty { avisoNumero })?.let {
            Text(it, Modifier.align(Alignment.TopEnd).padding(MARGEN).background(Tinta.superficie, MaterialTheme.shapes.medium).padding(horizontal = 22.dp, vertical = 12.dp),
                fontFamily = GeistMono, fontSize = 30.sp)
        }
        if (opciones) Opciones(jugador, r.haySiguiente, Modifier.align(Alignment.CenterEnd), siguiente = { opciones = false; r.siguiente() }) { opciones = false }
    }
}

private class Pista(val nombre: String, val activa: Boolean, val elegir: () -> Unit)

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
    val primero = remember { FocusRequester() }
    val audios = remember { pistas(jugador, C.TRACK_TYPE_AUDIO) }
    val subtitulos = remember {
        val hay = pistas(jugador, C.TRACK_TYPE_TEXT)
        if (hay.isEmpty()) hay else listOf(Pista("Sin subtítulos", hay.none { it.activa }) {
            jugador.trackSelectionParameters = jugador.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        }) + hay
    }
    LaunchedEffect(Unit) { withFrameNanos { }; primero.enfocar() }
    LazyColumn(modifier.width(330.dp).fillMaxHeight().background(Tinta.superficie.copy(.97f)).focusGroup(),
        contentPadding = PaddingValues(start = 24.dp, end = MARGEN, top = MARGEN_ALTO, bottom = MARGEN_ALTO), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item("cerrar") { BotonTele("Volver al video", Simbolo.Volver, Modifier.fillMaxWidth().focusRequester(primero), alPulsar = cerrar) }
        if (haySiguiente) item("siguiente") { BotonTele("Siguiente capítulo", Simbolo.Siguiente, Modifier.fillMaxWidth(), alPulsar = siguiente) }
        for ((titulo, lista) in listOf("Audio" to audios, "Subtítulos" to subtitulos)) if (lista.isNotEmpty()) {
            item(titulo) { Text(titulo, Modifier.padding(top = 12.dp), Tinta.suave, style = MaterialTheme.typography.titleMedium) }
            items(lista) { BotonTele(it.nombre, if (it.activa) Simbolo.Listo else null, Modifier.fillMaxWidth(), it.activa) { it.elegir(); cerrar() } }
        }
    }
}
