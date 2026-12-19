package tv.kumikitv.app.ui.tele

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import tv.kumikitv.app.*
import tv.kumikitv.app.datos.*
import tv.kumikitv.app.ui.*

@Composable
internal fun CanalTele(canal: Elemento, modifier: Modifier, abrir: () -> Unit) {
    Enfocable(abrir, modifier) { foco ->
        Row(Modifier.fillMaxWidth().height(64.dp).background(if (foco) Tinta.papel else Tinta.superficie).padding(9.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Arte(canal, Modifier.size(60.dp, 46.dp))
            Column(Modifier.weight(1f)) {
                Text(canal.nombre, color = if (foco) Tinta.fondo else Tinta.papel, style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (canal.numero.isNotEmpty()) Text(canal.numero, color = if (foco) Tinta.realce else Tinta.lila,
                    fontFamily = GeistMono, fontSize = 15.sp, lineHeight = 19.sp, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun Nota(nota: Float, modifier: Modifier = Modifier) {
    Row(modifier, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Icono(Simbolo.Estrella, Modifier.size(16.dp), Tinta.aviso)
        Text("%.1f".format(Locale.US, nota), fontFamily = GeistMono, fontSize = 14.sp, lineHeight = 18.sp)
    }
}

@Composable
internal fun CartelTele(e: Elemento, modifier: Modifier, abrir: () -> Unit) {
    Enfocable(abrir, modifier.fillMaxWidth(), nombre = e.titulo) { foco ->
        Column(Modifier.background(if (foco) Tinta.papel else Tinta.fondo)) {
            Box(Modifier.padding(4.dp)) {
                Arte(e, Modifier.fillMaxWidth().aspectRatio(2f / 3f).border(2.dp, Tinta.fondo, MaterialTheme.shapes.small))
                e.calificacion?.let { Nota(it, Modifier.align(Alignment.BottomStart).padding(6.dp)
                    .background(Tinta.fondo.copy(.94f), MaterialTheme.shapes.small).padding(horizontal = 6.dp, vertical = 2.dp)) }
            }
            Text(e.titulo, Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                color = if (foco) Tinta.fondo else Tinta.papel, style = MaterialTheme.typography.titleMedium,
                lineHeight = 19.sp, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun EstadoCatalogo(estado: EstadoLista?, tipo: Tipo, modelo: Modelo, menu: FocusRequester) {
    val nombre = when (tipo) {
        Tipo.VIVO -> "los canales"
        Tipo.PELICULA -> "las películas"
        Tipo.SERIE -> "las series"
    }
    Row(Modifier.fillMaxWidth().background(Tinta.superficie, MaterialTheme.shapes.medium).padding(14.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icono(tipo.icono, Modifier.size(24.dp), Tinta.lila)
        Text(when (estado) {
            is EstadoLista.Error -> "No se pudieron cargar $nombre."
            is EstadoLista.Lista -> "Por ahora no hay nada en esta sección."
            else -> "Cargando $nombre…"
        }, Modifier.weight(1f))
        if (estado is EstadoLista.Error) BotonTele("Reintentar", Simbolo.Reiniciar, Modifier.focusProperties { left = menu }) {
            menu.enfocar()
            modelo.cargar(tipo)
        }
    }
}

@Composable
internal fun CatalogoTele(modelo: Modelo, tipo: Tipo, menu: FocusRequester) {
    val estado = modelo.listas[tipo]
    val vivo = tipo == Tipo.VIVO
    var elegida by rememberSaveable(tipo) { mutableStateOf<String?>(null) }
    val lista = estado as? EstadoLista.Lista
    val categoria = lista?.categorias?.firstOrNull { it.id == elegida }
    val visibles = categoria?.elementos ?: lista?.elementos.orEmpty()
    val pestaña = remember { FocusRequester() }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().focusGroup(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            if (vivo) Text("TV en vivo", style = MaterialTheme.typography.headlineMedium)
            else for (opcion in listOf(Tipo.PELICULA, Tipo.SERIE)) {
                BotonTele(if (opcion == Tipo.PELICULA) "Películas" else "Series", opcion.icono,
                    (if (tipo == opcion) Modifier.focusRequester(pestaña) else Modifier)
                        .focusProperties { up = menu; if (opcion == Tipo.PELICULA) left = menu },
                    activo = tipo == opcion, plano = true) { modelo.elegirCine(opcion) }
            }
            Spacer(Modifier.weight(1f))
            if (vivo) {
                Icono(Simbolo.Buscar, Modifier.size(19.dp), Tinta.suave)
                Text("Busca por nombre o número en el menú", color = Tinta.suave)
                Spacer(Modifier.width(14.dp))
            }
            if (lista != null) Text("%,d".format(Locale.US, visibles.size) + when (tipo) {
                Tipo.VIVO -> if (visibles.size == 1) " canal" else " canales"
                Tipo.PELICULA -> if (visibles.size == 1) " película" else " películas"
                Tipo.SERIE -> if (visibles.size == 1) " serie" else " series"
            }, color = Tinta.lila, fontFamily = GeistMono, fontSize = 14.sp)
        }
        if (lista == null || visibles.isEmpty()) EstadoCatalogo(estado, tipo, modelo, menu)
        else key(tipo) {
            Row(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp)) {
                val activa = remember { FocusRequester() }
                if (lista.categorias.isNotEmpty()) LazyColumn(Modifier.width(186.dp).fillMaxHeight()
                    .focusRestorer(activa).focusGroup(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    items(lista.categorias.size + 1, key = { if (it == 0) "todo" else "cat-${lista.categorias[it - 1].id}" }) { i ->
                        val grupo = lista.categorias.getOrNull(i - 1)
                        val actual = grupo == categoria
                        BotonTele(grupo?.nombre ?: "Todo", null, Modifier.fillMaxWidth()
                            .then(if (actual) Modifier.focusRequester(activa) else Modifier)
                            .focusProperties { left = menu; if (i == 0) up = if (vivo) menu else pestaña },
                            actual, plano = true) { elegida = grupo?.id }
                    }
                }
                key(categoria?.id) {
                    val primero = remember { FocusRequester() }
                    val columnas = if (vivo) 2 else if (lista.categorias.isEmpty()) 6 else 5
                    LazyVerticalGrid(GridCells.Fixed(columnas), Modifier.weight(1f).fillMaxHeight().focusRestorer(primero).focusGroup(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        itemsIndexed(visibles, key = { _, e -> e.id }) { i, e ->
                            val m = (if (i == 0) Modifier.focusRequester(primero) else Modifier).focusProperties {
                                if (i < columnas) up = if (vivo) menu else pestaña
                                if (i % columnas == 0 && lista.categorias.isEmpty()) left = menu
                            }
                            if (vivo) CanalTele(e, m) { modelo.verCanal(e, visibles) }
                            else CartelTele(e, m) { modelo.abrir(e) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun BuscarTele(modelo: Modelo, menu: FocusRequester) {
    var texto by rememberSaveable { mutableStateOf("") }
    val consulta = texto.trim()
    val campo = remember { FocusRequester() }
    LaunchedEffect(Unit) { Tipo.entries.forEach(modelo::asegurar) }
    val listas = modelo.listas
    val hallados by produceState<Map<Tipo, List<Elemento>>?>(null, consulta, listas) {
        if (consulta.isEmpty()) { value = emptyMap(); return@produceState }
        value = null
        delay(220)
        value = withContext(Dispatchers.Default) {
            Tipo.entries.associateWith { tipo ->
                (listas[tipo] as? EstadoLista.Lista)?.elementos.orEmpty()
                    .filter { coincide(consulta, it.paraBuscar) || (tipo == Tipo.VIVO && it.numero == consulta) }
            }.filterValues { it.isNotEmpty() }
        }
    }
    Column(Modifier.imePadding(), Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CampoTele("Canal, película o serie", Simbolo.Buscar, texto, { texto = it },
                Modifier.weight(1f).focusRequester(campo).focusProperties { up = menu; left = menu })
            if (texto.isNotEmpty()) BotonTele("Borrar", Simbolo.Cerrar) { campo.enfocar(); texto = "" }
        }
        if (consulta.isEmpty()) Box(Modifier.fillMaxSize()) {
            Paisaje(Modifier.matchParentSize())
            Text("También puedes buscar por número de canal.", Modifier.padding(top = 32.dp))
        } else key(consulta) {
            val peliculas = hallados?.get(Tipo.PELICULA).orEmpty()
            val series = hallados?.get(Tipo.SERIE).orEmpty()
            val juntas = peliculas.size in 1..3 && series.size in 1..3
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                for (tipo in Tipo.entries) {
                    if (juntas && tipo != Tipo.VIVO) continue
                    val lista = hallados?.get(tipo)
                    if (!lista.isNullOrEmpty()) item(tipo) {
                        Fila(when (tipo) { Tipo.VIVO -> "Canales"; Tipo.PELICULA -> "Películas"; Tipo.SERIE -> "Series" },
                            lista, { it.clave }, menu = menu) { e, m ->
                            if (tipo == Tipo.VIVO) CanalTele(e, m.width(280.dp)) { modelo.verCanal(e, lista) }
                            else CartelTele(e, m.width(128.dp)) { modelo.abrir(e) }
                        }
                    } else if (listas[tipo] !is EstadoLista.Lista) item(tipo) { EstadoCatalogo(listas[tipo], tipo, modelo, menu) }
                }
                if (juntas) item("cine") {
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        for ((titulo, lista) in listOf("Películas" to peliculas, "Series" to series)) {
                            Column(Modifier.weight(1f)) {
                                Fila(titulo, lista, { it.clave }, menu = if (titulo == "Películas") menu else null) { e, m ->
                                    CartelTele(e, m.width(128.dp)) { modelo.abrir(e) }
                                }
                            }
                        }
                    }
                }
                if (hallados.isNullOrEmpty() && Tipo.entries.all { listas[it] is EstadoLista.Lista }) item {
                    Text(if (hallados == null) "Buscando…" else "No hay resultados para «$consulta».", color = Tinta.suave)
                }
            }
        }
    }
}
