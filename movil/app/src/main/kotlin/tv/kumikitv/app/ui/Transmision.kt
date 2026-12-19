package tv.kumikitv.app.ui

import android.content.Context
import tv.kumikitv.app.esTele
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability

/**
 * Transmitir a la TV necesita los servicios de Google (Chromecast, Google TV, TVs con Chromecast).
 * En aparatos sin ellos (muchas cajas de TV) el botón simplemente no aparece.
 */
internal object Transmision {
    /**
     * Los canales en vivo no se ven en el Chromecast: el servidor del proveedor no manda los permisos
     * (CORS) que pide la TV. Cuando los tenga, con poner esto en verdadero vuelve el botón en los canales.
     */
    const val CANALES_EN_TV = false

    private var disponible: Boolean? = null

    /** Nombre de la TV conectada, aunque todavía no se haya puesto nada; null si no hay. */
    var tv by mutableStateOf<String?>(null)
        private set

    fun disponible(contexto: Context): Boolean = !esTele(contexto) && (disponible ?: try {
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(contexto) == ConnectionResult.SUCCESS &&
            contexto(contexto) != null
    } catch (_: Exception) {
        false
    }.also { disponible = it })

    @Suppress("DEPRECATION")
    private fun contexto(contexto: Context): CastContext? = try {
        CastContext.getSharedInstance(contexto.applicationContext)
    } catch (_: Exception) {
        null
    }

    fun selector(contexto: Context): MediaRouteSelector? =
        if (disponible(contexto)) contexto(contexto)?.mergedSelector else null

    /** Nombre de la TV a la que se está transmitiendo. */
    fun nombreTv(contexto: Context): String? =
        if (disponible(contexto)) contexto(contexto)?.sessionManager?.currentCastSession?.castDevice?.friendlyName else null

    /** ¿La TV ya está reproduciendo algo de esta app? (por ejemplo, después de cerrarla y abrirla). */
    fun tvConVideo(contexto: Context): Boolean =
        disponible(contexto) && contexto(contexto)?.sessionManager?.currentCastSession?.remoteMediaClient?.mediaInfo != null

    /** Avisa cada vez que la app queda conectada a una TV. */
    fun alConectar(contexto: Context, accion: () -> Unit) {
        if (!disponible(contexto)) return
        contexto(contexto)?.addCastStateListener { estado ->
            val conectada = estado == com.google.android.gms.cast.framework.CastState.CONNECTED
            tv = if (conectada) nombreTv(contexto) ?: "la TV" else null
            if (conectada) accion()
        }
    }

    private val buscando = object : MediaRouter.Callback() {}

    /**
     * Búsqueda ligera de TVs mientras la app está a la vista: sin ella Google no retoma
     * la sesión con una TV que siguió reproduciendo después de cerrar la app.
     */
    fun buscar(contexto: Context, activa: Boolean) {
        val selector = selector(contexto) ?: return
        val router = MediaRouter.getInstance(contexto)
        if (activa) router.addCallback(selector, buscando, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
        else router.removeCallback(buscando)
    }

    fun cliente(contexto: Context) =
        if (disponible(contexto)) contexto(contexto)?.sessionManager?.currentCastSession?.remoteMediaClient else null

    fun desconectar(contexto: Context) {
        if (disponible(contexto)) contexto(contexto)?.sessionManager?.endCurrentSession(true)
    }
}

/** Botón del reproductor: abre la lista de TVs con el mismo estilo de la app. */
@Composable
internal fun BotonTransmitir(conectado: Boolean) {
    var abierto by remember { mutableStateOf(false) }
    val contexto = LocalContext.current
    // Mientras el botón está a la vista se sigue buscando TVs: si la búsqueda se apaga,
    // Google descarta la lista y una conexión que apenas empieza se cancela.
    DisposableEffect(Unit) {
        val selector = Transmision.selector(contexto)
        val router = MediaRouter.getInstance(contexto)
        val nada = object : MediaRouter.Callback() {}
        if (selector != null) router.addCallback(selector, nada, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
        onDispose { router.removeCallback(nada) }
    }
    IconButton(onClick = { abierto = true },
        modifier = Modifier.semantics { contentDescription = if (conectado) "Viendo en la TV" else "Ver en la TV" }) {
        Box(Modifier.size(40.dp).background(if (conectado) Tinta.lila.copy(.18f) else Color.Transparent, CircleShape),
            Alignment.Center) {
            Icono(Simbolo.Transmitir, Modifier.size(23.dp), if (conectado) Tinta.lila else Tinta.papel)
        }
    }
    if (abierto) PanelTelevisores { abierto = false }
}

private val numeroDeSerie = Regex("^[0-9A-F]{12,}$")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PanelTelevisores(cerrar: () -> Unit) {
    val contexto = LocalContext.current
    val selector = remember { Transmision.selector(contexto) } ?: return
    val router = remember { MediaRouter.getInstance(contexto) }
    var version by remember { mutableIntStateOf(0) }
    DisposableEffect(router) {
        val avisar = object : MediaRouter.Callback() {
            override fun onRouteAdded(r: MediaRouter, ruta: MediaRouter.RouteInfo) { version++ }
            override fun onRouteRemoved(r: MediaRouter, ruta: MediaRouter.RouteInfo) { version++ }
            override fun onRouteChanged(r: MediaRouter, ruta: MediaRouter.RouteInfo) { version++ }
            override fun onRouteSelected(r: MediaRouter, ruta: MediaRouter.RouteInfo, razon: Int) { version++ }
            override fun onRouteUnselected(r: MediaRouter, ruta: MediaRouter.RouteInfo, razon: Int) { version++ }
        }
        router.addCallback(selector, avisar, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
        onDispose { router.removeCallback(avisar) }
    }
    val rutas = remember(version) {
        router.routes.filter { !it.isDefaultOrBluetooth && it.isEnabled && it.matchesSelector(selector) }
            .sortedBy { it.name.toString() }
    }
    val elegida = remember(version) { router.selectedRoute.takeIf { it.matchesSelector(selector) && !it.isDefaultOrBluetooth } }
    // La TV elegida tarda unos segundos en responder: el panel espera y se cierra al conectar.
    var pedida by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(version, pedida) {
        val ruta = rutas.firstOrNull { it.id == pedida } ?: return@LaunchedEffect
        if (elegida?.id == pedida && ruta.connectionState == MediaRouter.RouteInfo.CONNECTION_STATE_CONNECTED) cerrar()
    }
    LaunchedEffect(pedida) {
        if (pedida != null) {
            kotlinx.coroutines.delay(20_000)
            if (elegida?.id != pedida) pedida = null
        }
    }

    ModalBottomSheet(onDismissRequest = cerrar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Tinta.superficie, dragHandle = null) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 12.dp, bottom = 20.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Ver en la TV", style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = cerrar, modifier = Modifier.semantics { contentDescription = "Cerrar" }) {
                    Icono(Simbolo.Cerrar, Modifier.size(22.dp))
                }
            }
            if (rutas.isEmpty()) {
                Row(Modifier.padding(vertical = 18.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    Text("Buscando TVs en tu Wi-Fi…", color = Tinta.suave)
                }
                Text("El celular y la TV deben estar en la misma red Wi-Fi, y la TV encendida.",
                    color = Tinta.suave, style = MaterialTheme.typography.bodySmall)
            }
            LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(rutas, key = { it.id }) { ruta ->
                    val activa = ruta.id == elegida?.id
                    val conectando = ruta.connectionState == MediaRouter.RouteInfo.CONNECTION_STATE_CONNECTING ||
                        (ruta.id == pedida && ruta.connectionState != MediaRouter.RouteInfo.CONNECTION_STATE_CONNECTED)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(MaterialTheme.shapes.medium)
                            .background(if (activa) Tinta.lila.copy(.14f) else Color.Transparent)
                            .selectable(activa, role = Role.Button) {
                                if (activa) cerrar() else { pedida = ruta.id; ruta.select() }
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(Modifier.size(42.dp).background(Tinta.realce, CircleShape)
                            .border(1.dp, if (activa) Tinta.lila else Tinta.filete, CircleShape), Alignment.Center) {
                            Icono(Simbolo.Tv, Modifier.size(21.dp), if (activa) Tinta.lila else Tinta.papel)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(ruta.name.toString(), color = if (activa) Tinta.lila else Tinta.papel,
                                style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val detalle = when {
                                conectando -> "Conectando… La TV puede tardar unos segundos."
                                activa -> "Viendo aquí"
                                numeroDeSerie.matches(ruta.name.toString()) -> "TV sin nombre"
                                else -> ""
                            }
                            if (detalle.isNotEmpty()) Text(detalle, color = Tinta.suave,
                                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            if (elegida != null) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { router.unselect(MediaRouter.UNSELECT_REASON_STOPPED); cerrar() },
                    Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) {
                    Text("Dejar de transmitir")
                }
            }
        }
    }
}
