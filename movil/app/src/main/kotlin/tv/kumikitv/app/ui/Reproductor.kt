package tv.kumikitv.app.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.View
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import tv.kumikitv.app.Modelo
import tv.kumikitv.app.datos.Elemento
import tv.kumikitv.app.datos.Tipo

@OptIn(UnstableApi::class)
@Composable
fun Reproductor(modelo: Modelo, inicial: Elemento) {
    val r = modelo.reproductorDe(inicial)
    val reproductor = r.jugador ?: return
    val elemento = r.actual ?: inicial
    val contexto = LocalContext.current
    val puedeTransmitir = remember { Transmision.disponible(contexto) }
    val enTv = r.enTv
    val vivo = elemento.tipo == Tipo.VIVO
    var verDatos by remember { mutableStateOf(false) }
    var controles by remember { mutableStateOf(true) }

    LifecycleStartEffect(reproductor) {
        // Si se está viendo en la TV, bloquear el celular no debe pausarla.
        onStopOrDispose { if (r.enTv == null) reproductor.pause() }
    }
    PantallaCompleta()

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { PlayerView(it) },
            modifier = Modifier.fillMaxSize(),
            update = { vista ->
                vista.player = reproductor
                vista.keepScreenOn = enTv == null
                vista.setShowSubtitleButton(true)
                vista.setShowPreviousButton(r.haySiguiente || elemento.episodio)
                vista.setShowNextButton(r.haySiguiente)
                vista.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                // Los errores se explican con nuestras palabras, no con el texto de la biblioteca.
                vista.setErrorMessageProvider { android.util.Pair(0, "") }
                vista.setControllerVisibilityListener(
                    PlayerView.ControllerVisibilityListener { controles = it == View.VISIBLE },
                )
                // En vivo no hay principio ni fin: sin barra de avance ni saltos de 10 s.
                vista.setShowFastForwardButton(!vivo)
                vista.setShowRewindButton(!vivo)
                val avance = if (vivo) View.GONE else View.VISIBLE
                vista.findViewById<View>(androidx.media3.ui.R.id.exo_progress)?.visibility = avance
                vista.findViewById<View>(androidx.media3.ui.R.id.exo_time)?.visibility = avance
                // Mientras se ve en la TV, los controles quedan siempre a la vista en el celular.
                vista.controllerShowTimeoutMs = if (enTv != null) 0 else 5_000
                if (enTv != null) vista.showController()
            },
            onRelease = { it.player = null },
        )
        val error = r.fallo
        if (error != null) {
            Column(
                Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Tinta.superficie, Tinta.fondo)))
                    .safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
            ) {
                Icono(elemento.tipo.icono, Modifier.size(32.dp), Tinta.lila)
                Text(elemento.tituloCompleto, style = MaterialTheme.typography.titleLarge, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                Text(explicar(error, elemento, enTv), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
                Text(
                    "${error.errorCodeName}\n${r.datos}", color = Tinta.suave, textAlign = TextAlign.Center,
                    fontFamily = GeistMono, style = MaterialTheme.typography.bodySmall,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                    Button(onClick = r::reintentar) { Text("Reintentar") }
                    if (r.haySiguiente) OutlinedButton(onClick = r::siguiente) { Text("Siguiente capítulo") }
                    OutlinedButton(onClick = modelo::cerrarVideo) { Text("Volver") }
                }
            }
        } else AnimatedVisibility(controles || verDatos || enTv != null, enter = fadeIn(), exit = fadeOut()) {
            Column(Modifier.fillMaxWidth().background(
                Brush.verticalGradient(listOf(Tinta.fondo.copy(.94f), Color.Transparent))
            ).safeDrawingPadding().padding(horizontal = 12.dp, vertical = 6.dp)) {
                BarraReproductor(elemento, r.haySiguiente, puedeTransmitir, enTv != null,
                    modelo::cerrarVideo, r::siguiente) { verDatos = !verDatos }
                enTv?.let { tv ->
                    Row(
                        Modifier.padding(top = 4.dp).background(Tinta.lila.copy(.16f), CircleShape)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icono(Simbolo.Transmitir, Modifier.size(20.dp), Tinta.lila)
                        Text("Viendo en $tv. Puedes volver al catálogo: la TV sigue.", color = Tinta.lila,
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
                r.avisoTv?.let { aviso ->
                    LaunchedEffect(aviso) { kotlinx.coroutines.delay(9_000); r.avisoTv = null }
                    Row(
                        Modifier.padding(top = 4.dp).background(Tinta.aviso.copy(.16f), CircleShape)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icono(Simbolo.Transmitir, Modifier.size(20.dp), Tinta.aviso)
                        Text(aviso, color = Tinta.aviso, style = MaterialTheme.typography.labelLarge)
                    }
                }
                if (verDatos) {
                    Text(
                        if (enTv != null) "En la TV no se pueden leer los formatos." else r.datos,
                        Modifier.padding(top = 6.dp).background(Tinta.superficie.copy(.95f), MaterialTheme.shapes.medium)
                            .padding(14.dp), Tinta.papel,
                        fontFamily = GeistMono, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
internal fun BarraReproductor(
    elemento: Elemento, haySiguiente: Boolean, puedeTransmitir: Boolean, conectado: Boolean,
    volver: () -> Unit, siguiente: () -> Unit, datos: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compacto = maxWidth < 660.dp * LocalDensity.current.fontScale
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compacto) 4.dp else 14.dp)) {
            BotonVolver(volver)
            Column(Modifier.weight(1f)) {
                Text(elemento.tituloCompleto, color = Tinta.papel, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                if (elemento.episodio) Text(elemento.nombre, color = Tinta.suave, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
            if (haySiguiente) {
                if (compacto) IconButton(siguiente, Modifier.semantics { contentDescription = "Siguiente capítulo" }) {
                    Icono(Simbolo.Siguiente, Modifier.size(22.dp), Tinta.lila)
                } else TextButton(siguiente) {
                    Text("Siguiente capítulo")
                    Icono(Simbolo.Siguiente, Modifier.padding(start = 8.dp).size(18.dp))
                }
            }
            if (puedeTransmitir && (elemento.tipo != Tipo.VIVO || Transmision.CANALES_EN_TV)) {
                BotonTransmitir(conectado)
            }
            IconButton(datos, Modifier.semantics { contentDescription = "Datos" }) {
                Icono(Simbolo.Info, Modifier.size(23.dp), Tinta.papel)
            }
        }
    }
}

/** Horizontal y sin barras del sistema mientras se ve el video; al salir todo vuelve a como estaba. */
@Composable
internal fun PantallaCompleta() {
    val actividad = LocalContext.current as? Activity ?: return
    val configuracion = LocalConfiguration.current
    val vertical = remember { configuracion.orientation == Configuration.ORIENTATION_PORTRAIT }
    DisposableEffect(actividad) {
        val vista = actividad.window.decorView
        val barras = WindowCompat.getInsetsController(actividad.window, vista)
        actividad.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        barras.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        barras.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            barras.show(WindowInsetsCompat.Type.systemBars())
            if (vertical) {
                // Con el giro automático apagado, algunos celulares se quedan en horizontal si solo se suelta:
                // primero se pide vertical y, ya girado, se deja libre otra vez.
                actividad.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                vista.postDelayed({
                    if (actividad.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT) {
                        actividad.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                }, 1_200)
            } else actividad.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
}

private fun explicar(error: PlaybackException, elemento: Elemento, enTv: String?): String {
    val que = when {
        elemento.tipo == Tipo.VIVO -> "Este canal"
        elemento.episodio -> "Este capítulo"
        elemento.tipo == Tipo.SERIE -> "Esta serie"
        else -> "Esta película"
    }
    val aparato = if (enTv != null) "la TV" else "este celular"
    return when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        -> "No se pudo llegar al video. Revisa tu internet e inténtalo otra vez."
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        -> "$que no está disponible ahora. También puede pasar si tu cuenta ya se está usando en otra pantalla."
        in 4000..4999 -> "$que viene en un formato que $aparato no puede abrir."
        else -> "$que no se pudo reproducir en $aparato."
    }
}
