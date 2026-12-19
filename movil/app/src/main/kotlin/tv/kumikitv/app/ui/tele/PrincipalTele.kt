package tv.kumikitv.app.ui.tele

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.kumikitv.app.*
import tv.kumikitv.app.datos.*
import tv.kumikitv.app.ui.*

internal enum class SeccionTele(val titulo: String, val simbolo: Simbolo) {
    BUSCAR("Buscar", Simbolo.Buscar), INICIO("Inicio", Simbolo.Casa), VIVO("TV en vivo", Simbolo.Tv),
    CINE("Películas y series", Simbolo.Cine), CUENTA("Tu cuenta", Simbolo.Cuenta),
}

@Composable
internal fun PrincipalTele(modelo: Modelo) {
    var seccion by rememberSaveable { mutableStateOf(SeccionTele.INICIO) }
    val posiciones = rememberSaveableStateHolder()
    val menu = remember { FocusRequester() }
    val contenido = remember { FocusRequester() }
    var enMenu by remember { mutableStateOf(true) }
    var entrar by remember { mutableStateOf(false) }
    fun ir(nueva: SeccionTele) {
        seccion = nueva
        modelo.irA(when (nueva) {
            SeccionTele.VIVO -> Seccion.VIVO
            SeccionTele.CINE -> Seccion.CINE
            else -> Seccion.INICIO
        })
    }
    BackHandler(!enMenu || seccion != SeccionTele.INICIO) {
        if (enMenu) ir(SeccionTele.INICIO) else menu.enfocar()
    }
    LaunchedEffect(seccion) {
        withFrameNanos { }
        if (entrar) {
            contenido.enfocar()
            entrar = false
        } else menu.enfocar()
    }
    Column(Modifier.fillMaxSize().background(Tinta.fondo)
        .padding(horizontal = MARGEN, vertical = MARGEN_ALTO)) {
        if (seccion == SeccionTele.INICIO) {
            VersionTele(modelo.actualizador, menu, Modifier.fillMaxWidth().padding(bottom = 8.dp), aviso = true)
        }
        Row(Modifier.fillMaxWidth().onFocusChanged { enMenu = it.hasFocus }.focusRestorer(menu).focusGroup(),
            Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Marca()
            SeccionTele.entries.forEach { opcion ->
                val actual = opcion == seccion
                BotonTele(opcion.titulo, opcion.simbolo,
                    (if (actual) Modifier.focusRequester(menu) else Modifier).onPreviewKeyEvent {
                        if (it.key != Key.DirectionDown) false else {
                            if (it.type == KeyEventType.KeyDown) {
                                if (actual) contenido.enfocar() else { ir(opcion); entrar = true }
                            }
                            true
                        }
                    }, actual, plano = true) {
                    if (actual) contenido.enfocar() else ir(opcion)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxSize().focusRequester(contenido).focusGroup()) {
            modelo.aviso?.let {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    Text(it, Modifier.weight(1f), Tinta.aviso)
                    BotonTele("Entendido", null) { menu.enfocar(); modelo.cerrarAviso() }
                }
            }
            posiciones.SaveableStateProvider(seccion.name) {
                when (seccion) {
                    SeccionTele.BUSCAR -> BuscarTele(modelo, menu)
                    SeccionTele.INICIO -> InicioTele(modelo, menu, ::ir)
                    SeccionTele.VIVO -> CatalogoTele(modelo, Tipo.VIVO, menu)
                    SeccionTele.CINE -> CatalogoTele(modelo, modelo.cine, menu)
                    SeccionTele.CUENTA -> CuentaTele(modelo, menu)
                }
            }
        }
    }
}

@Composable
private fun InicioTele(modelo: Modelo, menu: FocusRequester, ir: (SeccionTele) -> Unit) {
    val historial = modelo.historial
    val pendientes = historial.seguirViendo
    val nueva = pendientes.isEmpty() && historial.canales.isEmpty()
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (nueva) item("bienvenida") {
            Box(Modifier.fillMaxWidth().height(200.dp)) {
                Paisaje(Modifier.matchParentSize())
                Spacer(Modifier.matchParentSize().background(Brush.horizontalGradient(
                    0f to Tinta.fondo.copy(.74f), .43f to Tinta.fondo.copy(.65f), .66f to Tinta.fondo.copy(0f))))
                Column(Modifier.align(Alignment.CenterStart), Arrangement.spacedBy(12.dp)) {
                    Text("¿Qué quieres ver?", style = MaterialTheme.typography.headlineMedium)
                    Text("Aquí podrás seguir viendo lo que dejes a medias.", color = Tinta.suave)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BotonTele("TV en vivo", Simbolo.Tv, Modifier.focusProperties { left = menu }) { ir(SeccionTele.VIVO) }
                        BotonTele("Películas y series", Simbolo.Cine) { ir(SeccionTele.CINE) }
                    }
                }
            }
        }
        if (pendientes.isNotEmpty()) item("pendientes") {
            Fila("Seguir viendo", pendientes, { it.grupo }, portada = true, menu = menu) { avance, m ->
                val e = avance.elemento
                Enfocable({ modelo.retomar(avance) }, m.width(282.dp)) { foco ->
                    Row(Modifier.background(Brush.horizontalGradient(listOf(Tinta.realce, Tinta.superficie)))
                        .padding(10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Arte(e, Modifier.size(64.dp, 96.dp), e.serieImagen.ifBlank { e.imagen })
                        Column(Modifier.weight(1f), Arrangement.spacedBy(7.dp)) {
                            Text(if (e.episodio) e.serie else e.titulo, style = MaterialTheme.typography.titleMedium,
                                lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Progreso(avance)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icono(Simbolo.Play, Modifier.size(16.dp), if (foco) Tinta.papel else Tinta.lila)
                                Text((if (e.episodio && avance.posicion > 0) "T${e.temporada} E${e.capitulo} · " else "") + avance.restante,
                                    color = Tinta.suave, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
        if (historial.canales.isNotEmpty()) item("canales") {
            Fila("Canales recientes", historial.canales, { it.clave }, portada = pendientes.isEmpty(), menu = menu) { canal, m ->
                CanalTele(canal, m.width(210.dp)) { modelo.verCanal(canal, historial.canales) }
            }
        }
        for (tipo in Tipo.entries) {
            val estado = modelo.listas[tipo]
            val nuevas = (estado as? EstadoLista.Lista)?.novedades.orEmpty()
            if (estado is EstadoLista.Error || estado == EstadoLista.Cargando) item(tipo) {
                EstadoCatalogo(estado, tipo, modelo, menu)
            } else if (tipo != Tipo.VIVO && nuevas.isNotEmpty()) item(tipo) {
                Fila(if (tipo == Tipo.PELICULA) "Películas nuevas" else "Series con novedades", nuevas, { it.clave }, menu = menu) { e, m ->
                    CartelTele(e, m.width(136.dp)) { modelo.abrir(e) }
                }
            }
        }
    }
}

@Composable
internal fun <T> Fila(
    titulo: String, cosas: List<T>, clave: (T) -> Any, inicio: Int = 0,
    portada: Boolean = false, menu: FocusRequester? = null, contenido: @Composable (T, Modifier) -> Unit,
) {
    val primero = remember { FocusRequester() }
    Column {
        if (portada) Box(Modifier.fillMaxWidth().height(104.dp)) {
            Paisaje(Modifier.align(Alignment.CenterEnd).width(490.dp).fillMaxHeight())
            Spacer(Modifier.matchParentSize().background(Brush.horizontalGradient(
                .43f to Tinta.fondo, .63f to Tinta.fondo.copy(0f))))
            Text(titulo, Modifier.align(Alignment.BottomStart).padding(bottom = 14.dp), style = MaterialTheme.typography.headlineMedium)
        } else if (titulo.isNotBlank()) Text(titulo, Modifier.padding(bottom = 7.dp), style = MaterialTheme.typography.titleLarge)
        LazyRow(Modifier.fillMaxWidth().focusRestorer(primero).focusGroup(), rememberLazyListState(maxOf(0, inicio)),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(cosas, key = { _, it -> clave(it) }) { i, it ->
                val m = if (i == maxOf(0, inicio)) Modifier.focusRequester(primero) else Modifier
                contenido(it, if (i == 0 && menu != null) m.focusProperties { left = menu } else m)
            }
        }
    }
}

@Composable
private fun CuentaTele(modelo: Modelo, menu: FocusRequester) {
    val cuenta = modelo.cuenta
    var confirmar by remember { mutableStateOf(false) }
    val accion = remember { FocusRequester() }
    LaunchedEffect(Unit) { modelo.actualizarCuenta(); modelo.actualizador.revisar() }
    DisposableEffect(Unit) { onDispose { modelo.olvidarRenovacion() } }
    BackHandler(confirmar) { accion.enfocar(); confirmar = false }
    Box(Modifier.fillMaxSize()) {
        val fondo = Modifier.align(Alignment.BottomEnd).fillMaxWidth().fillMaxHeight(.54f)
        Paisaje(fondo)
        Spacer(fondo.background(Brush.verticalGradient(0f to Tinta.fondo, .32f to Tinta.fondo.copy(0f))))
        val catalogo = remember { FocusRequester() }
        Row(Modifier.align(Alignment.TopStart).fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
            Column(Modifier.width(446.dp).background(Tinta.fondo.copy(.91f), MaterialTheme.shapes.medium)
                .padding(18.dp), Arrangement.spacedBy(8.dp)) {
                Rotulo("SERVICIO")
                if (cuenta != null) {
                    Text(cuenta.plazo(), style = MaterialTheme.typography.headlineMedium)
                    Text("${cuenta.usuario}   ·   ${cuenta.estadoLegible}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (cuenta.conexionesMax != null) Text("Pantallas en uso   ${cuenta.conexionesActivas ?: 0} de ${cuenta.conexionesMax}")
                }
                if (modelo.errorCuenta != null) Text("No se pudo actualizar la cuenta.", color = Tinta.aviso)
                HorizontalDivider(color = Tinta.filete)
                if (confirmar) Text("Si cierras sesión, tendrás que volver a escribir tus datos.")
                else {
                    Text(modelo.renovacion.texto, Modifier.anunciar(),
                        color = if (modelo.renovacion == Renovacion.FALLO) Tinta.aviso else Tinta.suave)
                    BotonTele("Actualizar catálogo", if (modelo.renovacion == Renovacion.LISTA) Simbolo.Listo else Simbolo.Reiniciar,
                        Modifier.focusRequester(catalogo).focusProperties { left = menu }, alPulsar = modelo::actualizarCatalogo)
                    HorizontalDivider(color = Tinta.filete)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BotonTele(if (confirmar) "Cancelar" else "Cerrar sesión", if (confirmar) Simbolo.Volver else Simbolo.Cerrar,
                        Modifier.focusRequester(accion).focusProperties { left = menu }) { confirmar = !confirmar }
                    if (confirmar) BotonTele("Sí, cerrar sesión", Simbolo.Cerrar) { modelo.salir() }
                    else if (modelo.errorCuenta != null) BotonTele("Reintentar", Simbolo.Reiniciar) { accion.enfocar(); modelo.actualizarCuenta() }
                }
            }
            if (!confirmar) Column(Modifier.weight(1f).background(Tinta.fondo.copy(.91f), MaterialTheme.shapes.medium)
                .padding(18.dp), Arrangement.spacedBy(8.dp)) {
                Rotulo("APLICACIÓN")
                Text("Versión ${modelo.version}", color = Tinta.suave)
                VersionTele(modelo.actualizador, catalogo, Modifier.fillMaxWidth())
            }
        }
    }
}
