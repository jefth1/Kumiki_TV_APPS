package tv.kumikitv.app.ui.tele

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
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
    val ir = { nueva: SeccionTele ->
        seccion = nueva
        when (nueva) {
            SeccionTele.VIVO -> modelo.irA(Seccion.VIVO)
            SeccionTele.CINE -> modelo.irA(Seccion.CINE)
            else -> modelo.irA(Seccion.INICIO)
        }
    }
    BackHandler(seccion != SeccionTele.INICIO) { ir(SeccionTele.INICIO); menu.enfocar() }
    LaunchedEffect(Unit) { withFrameNanos { }; menu.enfocar() }
    Row(Modifier.fillMaxSize().background(Tinta.fondo)) {
        Column(Modifier.fillMaxHeight().width(224.dp).background(Tinta.superficie)
            .padding(start = 24.dp, end = 12.dp, top = MARGEN_ALTO, bottom = MARGEN_ALTO).focusRestorer(menu).focusGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Marca()
            Spacer(Modifier.height(12.dp))
            SeccionTele.entries.forEach {
                BotonTele(it.titulo, it.simbolo, Modifier.fillMaxWidth()
                    .then(if (it == seccion) Modifier.focusRequester(menu) else Modifier), it == seccion) { ir(it) }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight().focusGroup()) {
            modelo.aviso?.let { AvisoTele(it, modelo::cerrarAviso) }
            posiciones.SaveableStateProvider(seccion.name) {
                when (seccion) {
                    SeccionTele.BUSCAR -> BuscarTele(modelo)
                    SeccionTele.INICIO -> InicioTele(modelo) { ir(it) }
                    SeccionTele.VIVO -> CatalogoTele(modelo, Tipo.VIVO)
                    SeccionTele.CINE -> Column {
                        Row(Modifier.padding(start = 24.dp, top = MARGEN_ALTO).focusGroup(), Arrangement.spacedBy(10.dp)) {
                            for (tipo in listOf(Tipo.PELICULA, Tipo.SERIE)) BotonTele(
                                if (tipo == Tipo.PELICULA) "Películas" else "Series", tipo.icono, activo = modelo.cine == tipo,
                            ) { modelo.elegirCine(tipo) }
                        }
                        key(modelo.cine) { CatalogoTele(modelo, modelo.cine) }
                    }
                    SeccionTele.CUENTA -> CuentaTele(modelo)
                }
            }
        }
    }
}

@Composable
private fun AvisoTele(texto: String, cerrar: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = MARGEN, top = MARGEN_ALTO), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Text(texto, Modifier.weight(1f), Tinta.aviso, style = MaterialTheme.typography.bodyLarge)
        BotonTele("Entendido", null, alPulsar = cerrar)
    }
}

@Composable
private fun InicioTele(modelo: Modelo, ir: (SeccionTele) -> Unit) {
    val historial = modelo.historial
    LazyColumn(contentPadding = PaddingValues(top = MARGEN_ALTO, bottom = MARGEN_ALTO), verticalArrangement = Arrangement.spacedBy(22.dp)) {
        if (historial.seguirViendo.isNotEmpty()) item("pendientes") {
            Fila("Seguir viendo", historial.seguirViendo, { it.grupo }) { avance, m ->
                val e = avance.elemento
                Enfocable({ modelo.retomar(avance) }, m.width(300.dp)) {
                    Row(Modifier.background(Tinta.realce).padding(10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Arte(e, Modifier.width(72.dp).aspectRatio(2f / 3f), e.serieImagen.ifBlank { e.imagen })
                        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                            Text(if (e.episodio) e.serie else e.titulo, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text((if (e.episodio) "T${e.temporada} E${e.capitulo}  ·  " else "") + avance.restante, color = Tinta.suave, style = MaterialTheme.typography.bodySmall)
                            Progreso(avance)
                        }
                    }
                }
            }
        }
        if (historial.canales.isNotEmpty()) item("canales") {
            Fila("Canales recientes", historial.canales, { it.clave }) { canal, m -> CanalTele(canal, m.width(230.dp)) { modelo.verCanal(canal, historial.canales) } }
        }
        if (historial.seguirViendo.isEmpty() && historial.canales.isEmpty()) item("bienvenida") {
            Column(Modifier.padding(horizontal = 24.dp), Arrangement.spacedBy(14.dp)) {
                Text("¿Qué quieres ver?", style = MaterialTheme.typography.headlineMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BotonTele("Ver TV en vivo", Simbolo.Tv) { ir(SeccionTele.VIVO) }
                    BotonTele("Ver películas y series", Simbolo.Cine) { ir(SeccionTele.CINE) }
                }
            }
        }
        for (tipo in listOf(Tipo.PELICULA, Tipo.SERIE)) {
            val nuevas = (modelo.listas[tipo] as? EstadoLista.Lista)?.novedades.orEmpty()
            if (nuevas.isNotEmpty()) item(tipo) {
                Fila(if (tipo == Tipo.PELICULA) "Películas nuevas" else "Series con novedades", nuevas, { it.clave }) { e, m ->
                    CartelTele(e, Modifier.width(124.dp), m) { modelo.abrir(e) }
                }
            }
        }
    }
}

/** Fila horizontal. Al llegar por primera vez el foco cae en [inicio]; después, en lo último que se eligió ahí. */
@Composable
internal fun <T> Fila(titulo: String, cosas: List<T>, clave: (T) -> Any, inicio: Int = 0, contenido: @Composable (T, Modifier) -> Unit) {
    val primero = remember { FocusRequester() }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(titulo, Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleLarge)
        LazyRow(Modifier.focusRestorer(primero).focusGroup(), rememberLazyListState(maxOf(0, inicio)),
            contentPadding = PaddingValues(start = 24.dp, end = MARGEN, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(cosas, key = { _, it -> clave(it) }) { i, it ->
                contenido(it, if (i == maxOf(0, inicio)) Modifier.focusRequester(primero) else Modifier)
            }
        }
    }
}

@Composable
internal fun CanalTele(canal: Elemento, modifier: Modifier = Modifier, abrir: () -> Unit) {
    Enfocable(abrir, modifier, escala = 1.03f) { foco ->
        Row(Modifier.fillMaxWidth().background(if (foco) Tinta.realce else Tinta.superficie).padding(10.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Arte(canal, Modifier.size(62.dp, 44.dp))
            Column(Modifier.weight(1f)) {
                Text(canal.nombre, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (canal.numero.isNotEmpty()) Text(canal.numero, color = Tinta.suave, fontFamily = GeistMono, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun CartelTele(e: Elemento, modifier: Modifier = Modifier, foco: Modifier = Modifier, abrir: () -> Unit) {
    Column(modifier, Arrangement.spacedBy(7.dp)) {
        Enfocable(abrir, foco.fillMaxWidth(), nombre = e.titulo) {
            Arte(e, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
            e.calificacion?.let { Calificacion(it, Modifier.align(Alignment.BottomStart).padding(6.dp)
                .background(Tinta.fondo.copy(.9f), MaterialTheme.shapes.small).padding(horizontal = 7.dp, vertical = 3.dp)) }
        }
        Text(e.titulo, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Categorías a la izquierda y resultados a la derecha. Con «derecha» se pasa de una columna a la otra. */
@Composable
private fun CatalogoTele(modelo: Modelo, tipo: Tipo) {
    var elegida by rememberSaveable { mutableStateOf<String?>(null) }
    when (val lista = modelo.listas[tipo]) {
        null, EstadoLista.Cargando -> Centro { CircularProgressIndicator() }
        is EstadoLista.Error -> Centro {
            Text("No se pudo cargar esta sección.", style = MaterialTheme.typography.titleLarge)
            BotonTele("Reintentar", Simbolo.Reiniciar) { modelo.cargar(tipo) }
        }
        is EstadoLista.Lista -> Row(Modifier.fillMaxSize()) {
            val visibles = lista.categorias.firstOrNull { it.id == elegida }?.elementos ?: lista.elementos
            val activa = remember { FocusRequester() }
            val primero = remember(elegida) { FocusRequester() }
            val relleno = PaddingValues(vertical = if (tipo == Tipo.VIVO) MARGEN_ALTO else 16.dp)
            if (lista.categorias.isNotEmpty()) LazyColumn(Modifier.width(210.dp).fillMaxHeight().padding(start = 24.dp).focusRestorer(activa).focusGroup(),
                contentPadding = relleno, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item("todas") { BotonTele("Todo", null, Modifier.fillMaxWidth().then(if (elegida == null) Modifier.focusRequester(activa) else Modifier), elegida == null) { elegida = null } }
                items(lista.categorias, key = { it.id }) {
                    BotonTele(it.nombre, null, Modifier.fillMaxWidth().then(if (elegida == it.id) Modifier.focusRequester(activa) else Modifier), elegida == it.id) { elegida = it.id }
                }
            }
            key(elegida) {
                LazyVerticalGrid(if (tipo == Tipo.VIVO) GridCells.Adaptive(230.dp) else GridCells.Adaptive(112.dp),
                    Modifier.weight(1f).fillMaxHeight().focusRestorer(primero).focusGroup(),
                    contentPadding = PaddingValues(start = 20.dp, end = MARGEN, top = relleno.calculateTopPadding(), bottom = MARGEN_ALTO),
                    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    itemsIndexed(visibles, key = { _, e -> e.id }) { i, e ->
                        val m = if (i == 0) Modifier.focusRequester(primero) else Modifier
                        if (tipo == Tipo.VIVO) CanalTele(e, m) { modelo.verCanal(e, visibles) } else CartelTele(e, foco = m) { modelo.abrir(e) }
                    }
                }
            }
        }
    }
}

/** Busca a la vez en canales, películas y series. */
@Composable
private fun BuscarTele(modelo: Modelo) {
    var texto by rememberSaveable { mutableStateOf("") }
    val consulta = texto.trim()
    LaunchedEffect(Unit) { Tipo.entries.forEach(modelo::asegurar) }
    val hallados by produceState(emptyMap<Tipo, List<Elemento>>(), consulta, modelo.listas) {
        if (consulta.isEmpty()) { value = emptyMap(); return@produceState }
        delay(250)
        val listas = modelo.listas
        value = withContext(Dispatchers.Default) {
            Tipo.entries.associateWith { tipo ->
                (listas[tipo] as? EstadoLista.Lista)?.elementos.orEmpty().asSequence()
                    .filter { coincide(consulta, it.paraBuscar) || (tipo == Tipo.VIVO && it.numero == consulta) }.take(40).toList()
            }.filterValues { it.isNotEmpty() }
        }
    }
    Column(Modifier.padding(top = MARGEN_ALTO), Arrangement.spacedBy(16.dp)) {
        OutlinedTextField(texto, { texto = it }, Modifier.padding(start = 24.dp, end = MARGEN).fillMaxWidth(),
            label = { Text("Canal, película o serie") }, singleLine = true, shape = MaterialTheme.shapes.medium)
        if (consulta.isNotEmpty() && hallados.isEmpty()) Text("No hay resultados para «$consulta».", Modifier.padding(horizontal = 24.dp), Tinta.suave)
        LazyColumn(contentPadding = PaddingValues(bottom = MARGEN_ALTO), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            for ((tipo, lista) in hallados) item(tipo) {
                Fila(when (tipo) { Tipo.VIVO -> "Canales"; Tipo.PELICULA -> "Películas"; Tipo.SERIE -> "Series" }, lista, { it.clave }) { e, m ->
                    if (tipo == Tipo.VIVO) CanalTele(e, m.width(230.dp)) { modelo.verCanal(e, lista) }
                    else CartelTele(e, Modifier.width(124.dp), m) { modelo.abrir(e) }
                }
            }
        }
    }
}

@Composable
private fun CuentaTele(modelo: Modelo) {
    val cuenta = modelo.cuenta
    var confirmar by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { modelo.actualizarCuenta() }
    Column(Modifier.padding(start = 24.dp, end = MARGEN, top = MARGEN_ALTO), Arrangement.spacedBy(14.dp)) {
        Text("Tu cuenta", style = MaterialTheme.typography.headlineMedium)
        if (cuenta != null) {
            Text(cuenta.plazo(), color = Tinta.lila, style = MaterialTheme.typography.titleLarge)
            Text("Usuario: ${cuenta.usuario}  ·  ${cuenta.estadoLegible}")
            if (cuenta.conexionesMax != null) Text("Pantallas en uso: ${cuenta.conexionesActivas ?: 0} de ${cuenta.conexionesMax}", color = Tinta.suave)
        }
        Text("Versión ${modelo.version}", color = Tinta.suave)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!confirmar) BotonTele("Cerrar sesión", Simbolo.Cerrar) { confirmar = true }
            else {
                BotonTele("Sí, cerrar sesión", Simbolo.Cerrar) { modelo.salir() }
                BotonTele("Cancelar", null) { confirmar = false }
            }
        }
    }
}
