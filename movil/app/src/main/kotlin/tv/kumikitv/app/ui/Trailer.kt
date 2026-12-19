package tv.kumikitv.app.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.viewinterop.AndroidView
import tv.kumikitv.app.Modelo
import tv.kumikitv.app.Trailer

/** El tráiler a pantalla completa. Si YouTube no deja verlo aquí, ofrece abrirlo en YouTube. */
@Composable
internal fun PantallaTrailer(modelo: Modelo, trailer: Trailer) {
    BackHandler(onBack = modelo::cerrarTrailer)
    val contexto = LocalContext.current
    var estado by remember(trailer) { mutableStateOf(EstadoVideo.CARGANDO) }
    PantallaCompleta()
    Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().background(Tinta.fondo).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            BotonVolver(modelo::cerrarTrailer)
            Text(trailer.titulo, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium)
            Text("Tráiler", color = Tinta.lila, style = MaterialTheme.typography.labelLarge)
        }
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            if (estado != EstadoVideo.FALLO) VideoYoutube(trailer.video, Modifier.fillMaxSize(),
                alListo = { estado = EstadoVideo.LISTO }, alFallar = { estado = EstadoVideo.FALLO }, alTerminar = modelo::cerrarTrailer)
            when (estado) {
                EstadoVideo.CARGANDO -> Text("Cargando tráiler…", color = Tinta.suave)
                EstadoVideo.FALLO -> Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icono(Simbolo.Cine, Modifier.size(32.dp), Tinta.lila)
                    Text("No se pudo reproducir el tráiler aquí.", textAlign = TextAlign.Center)
                    Button(onClick = { abrirEnYoutube(contexto, trailer.video) }) { Text("Abrir en YouTube") }
                }
                EstadoVideo.LISTO -> Unit
            }
        }
    }
}

internal enum class EstadoVideo { CARGANDO, LISTO, FALLO }

/** Reproductor oficial de YouTube (IFrame API) dentro de la app. [video] ya viene validado por `idYoutube`. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun VideoYoutube(
    video: String, modifier: Modifier, alListo: () -> Unit, alFallar: () -> Unit, alTerminar: () -> Unit,
) {
    val listo by rememberUpdatedState(alListo)
    val fallo by rememberUpdatedState(alFallar)
    val fin by rememberUpdatedState(alTerminar)
    // Sin internet o con YouTube bloqueado no llega ningún aviso: pasado este tiempo se ofrece otra salida.
    var respondio by remember(video) { mutableStateOf(false) }
    LaunchedEffect(video) {
        kotlinx.coroutines.delay(15_000)
        if (!respondio) fallo()
    }
    AndroidView(
        modifier = modifier,
        factory = { contexto ->
            WebView(contexto).apply {
                // Sin medidas fijas el WebView se ajusta a su contenido, que aquí todavía no existe: quedaría en cero.
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setBackgroundColor(android.graphics.Color.BLACK)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                webViewClient = object : WebViewClient() {
                    // El título y el logo del reproductor enlazan a YouTube: se abren fuera, no encima del tráiler.
                    override fun shouldOverrideUrlLoading(vista: WebView, pedido: WebResourceRequest): Boolean {
                        if (!pedido.isForMainFrame) return false
                        if (pedido.hasGesture()) abrirEnYoutube(contexto, video)
                        return true
                    }
                }
                addJavascriptInterface(object {
                    @JavascriptInterface fun cargo() { post { respondio = true; listo() } }
                    @JavascriptInterface fun error() { post { respondio = true; fallo() } }
                    @JavascriptInterface fun termino() { post { fin() } }
                }, "Kumiki")
                // YouTube exige saber qué app incrusta el video: la dirección base va como origen.
                loadDataWithBaseURL(ORIGEN, pagina(video), "text/html", "utf-8", null)
            }
        },
        onRelease = { it.loadUrl("about:blank"); it.destroy() },
    )
}

private const val ORIGEN = "https://tv.kumikitv.app"

private fun pagina(video: String) = """<!DOCTYPE html><html><head>
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body,iframe,#v{margin:0;border:0;width:100%;height:100%;background:#000;overflow:hidden}</style>
</head><body><div id="v"></div><script>
function onYouTubeIframeAPIReady(){new YT.Player('v',{videoId:'$video',width:'100%',height:'100%',
playerVars:{autoplay:1,playsinline:1,rel:0,fs:0,hl:'es',origin:'$ORIGEN'},
events:{onReady:function(e){Kumiki.cargo();e.target.playVideo()},
onStateChange:function(e){if(e.data===0)Kumiki.termino()},onError:function(){Kumiki.error()}}})}
</script><script src="https://www.youtube.com/iframe_api" onerror="Kumiki.error()"></script></body></html>"""

internal fun abrirEnYoutube(contexto: Context, video: String) =
    abrirEnlace(contexto, "https://www.youtube.com/watch?v=$video")

/** Cuando el proveedor no trae el tráiler. */
internal fun buscarTrailer(contexto: Context, titulo: String, anio: String) =
    abrirEnlace(contexto, "https://www.youtube.com/results?search_query=" + Uri.encode("$titulo $anio tráiler".replace("  ", " ")))

private fun abrirEnlace(contexto: Context, direccion: String) {
    try {
        contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(direccion)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // Un celular sin navegador ni YouTube: no hay dónde abrirlo.
    }
}
