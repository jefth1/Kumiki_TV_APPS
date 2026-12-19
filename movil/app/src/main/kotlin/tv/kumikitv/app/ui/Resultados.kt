package tv.kumikitv.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import tv.kumikitv.app.EstadoSerie
import tv.kumikitv.app.Modelo
import tv.kumikitv.app.datos.Elemento
import tv.kumikitv.app.datos.Temporada
import tv.kumikitv.app.datos.Tipo
import tv.kumikitv.app.datos.coincide

private fun columnas(tipo: Tipo) = GridCells.Adaptive(if (tipo == Tipo.VIVO) 320.dp else 101.dp)

@Composable
internal fun Cargando(tipo: Tipo) {
    val pulso by rememberInfiniteTransition(label = "Carga").animateFloat(.4f, .95f,
        infiniteRepeatable(tween(680), RepeatMode.Reverse), label = "Pulso")
    LazyVerticalGrid(columnas(tipo), Modifier.fillMaxSize().graphicsLayer { alpha = pulso },
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        userScrollEnabled = false) {
        items(12) {
            if (tipo == Tipo.VIVO) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(68.dp, 50.dp).background(Tinta.realce, MaterialTheme.shapes.small))
                    Box(Modifier.fillMaxWidth(.6f).height(14.dp).background(Tinta.realce, CircleShape))
                }
            } else Box(Modifier.aspectRatio(2f / 3f).background(Tinta.realce, MaterialTheme.shapes.small))
        }
    }
}

@Composable
internal fun Resultados(
    tipo: Tipo, todos: List<Elemento>, busqueda: String,
    alDesplazar: (Boolean) -> Unit = {}, alVer: (Elemento) -> Unit,
) {
    val consulta = busqueda.trim()
    val visibles by produceState(if (consulta.isEmpty()) todos else emptyList(), todos, consulta) {
        if (consulta.isEmpty()) {
            value = todos
            return@produceState
        }
        // Se espera a que termine de escribir: no se recorren 12 mil títulos por cada letra.
        delay(140)
        value = withContext(Dispatchers.Default) {
            todos.filter { coincide(consulta, it.paraBuscar) || it.numero == consulta }
        }
    }
    val estado = rememberLazyGridState()
    val filtrado = rememberLazyGridState()
    val activo = if (consulta.isEmpty()) estado else filtrado
    LaunchedEffect(activo) {
        snapshotFlow { activo.isScrollInProgress }.collect(alDesplazar)
    }
    DisposableEffect(Unit) { onDispose { alDesplazar(false) } }
    LaunchedEffect(consulta) {
        if (consulta.isNotEmpty()) filtrado.scrollToItem(0)
    }
    if (visibles.isEmpty()) {
        Centro {
            Icono(tipo.icono, Modifier.size(44.dp), Tinta.lila)
            Text(
                if (consulta.isEmpty()) "Tu proveedor no tiene nada en esta sección." else "No hay resultados para «$consulta».",
                color = Tinta.suave, textAlign = TextAlign.Center,
            )
        }
        return
    }
    val vivo = tipo == Tipo.VIVO
    LazyVerticalGrid(
        columns = columnas(tipo), modifier = Modifier.fillMaxSize(),
        state = activo,
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = if (vivo) 0.dp else 10.dp, bottom = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(if (vivo) 0.dp else 16.dp),
    ) {
        items(visibles, key = { it.id }) { elemento ->
            if (vivo) Canal(elemento) { alVer(elemento) }
            else Cartel(elemento) { alVer(elemento) }
        }
    }
}

@Composable
private fun Canal(canal: Elemento, abrir: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = abrir)
            .heightIn(min = 74.dp).padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(canal.numero, Modifier.widthIn(min = 26.dp, max = 48.dp), Tinta.suave,
                fontFamily = GeistMono, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 1)
            Arte(canal, Modifier.size(66.dp, 49.dp))
            Text(canal.nombre, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Box(Modifier.size(32.dp).background(Tinta.realce, CircleShape), Alignment.Center) {
                Icono(Simbolo.Play, Modifier.size(15.dp), Tinta.lila)
            }
        }
        HorizontalDivider(color = Tinta.filete.copy(.45f))
    }
}

// El proveedor suele incluir el año al final del título. Se muestra una sola vez.
private val anioFinal = Regex("""\s*\(((?:19|20)\d{2})\)$""")
private val Elemento.titulo get() = nombre.replace(anioFinal, "").ifBlank { nombre }
private val Elemento.anio get() = anioFinal.find(nombre)?.groupValues?.get(1) ?: estreno

@Composable
private fun Cartel(elemento: Elemento, abrir: () -> Unit) {
    Column(Modifier.clip(MaterialTheme.shapes.small).clickable(onClick = abrir),
        verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Arte(elemento, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
        Column {
            Text(elemento.titulo, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium,
                lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (elemento.anio.isNotEmpty()) Text(elemento.anio, style = MaterialTheme.typography.bodySmall, color = Tinta.suave)
        }
    }
}

@Composable
private fun Arte(elemento: Elemento, modifier: Modifier) {
    val canal = elemento.tipo == Tipo.VIVO
    val acento = when ((elemento.id.hashCode() and Int.MAX_VALUE) % 4) {
        0 -> Color(0xFF5D4361)
        1 -> Color(0xFF284C68)
        2 -> Color(0xFF4F417D)
        else -> Color(0xFF374B78)
    }
    val url = elemento.imagen
    var cargada by remember(url) { mutableStateOf(false) }
    Box(modifier.clip(MaterialTheme.shapes.small)
        .background(Brush.linearGradient(listOf(if (cargada) Tinta.realce else acento, Tinta.superficie))), Alignment.Center) {
        if (!cargada) Icono(elemento.tipo.icono, Modifier.size(if (canal) 23.dp else 34.dp), Tinta.lila)
        if (url.isNotEmpty()) {
            val opacidad by animateFloatAsState(if (cargada) 1f else 0f, tween(180), label = "Portada")
            AsyncImage(
                model = url, contentDescription = null,
                modifier = Modifier.fillMaxSize().padding(if (canal) 4.dp else 0.dp).graphicsLayer { alpha = opacidad },
                contentScale = if (canal) ContentScale.Fit else ContentScale.Crop,
                onSuccess = { cargada = true },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FichaSerie(serie: Elemento, modelo: Modelo, cerrar: () -> Unit) {
    LaunchedEffect(serie.id) { modelo.cargarSerie(serie) }
    val estado = modelo.series[serie.id]
    ModalBottomSheet(onDismissRequest = cerrar, containerColor = Tinta.superficie) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp)
            .padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Arte(serie, Modifier.width(106.dp).aspectRatio(2f / 3f))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(listOf("SERIE", serie.anio).filter { it.isNotEmpty() }.joinToString(" · "),
                        color = Tinta.lila, fontFamily = GeistMono, style = MaterialTheme.typography.labelMedium)
                    Text(serie.titulo, style = MaterialTheme.typography.titleLarge)
                    if (serie.genero.isNotBlank()) Text(serie.genero, color = Tinta.suave, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (serie.sinopsis.isNotBlank()) Text(serie.sinopsis, style = MaterialTheme.typography.bodyLarge)
            when (estado) {
                null, EstadoSerie.Cargando -> Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    Text("Cargando capítulos…", color = Tinta.suave)
                }
                is EstadoSerie.Error -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(estado.mensaje, color = Tinta.suave)
                    OutlinedButton(onClick = { modelo.cargarSerie(serie, forzar = true) }) { Text("Reintentar") }
                }
                is EstadoSerie.Lista -> Capitulos(estado.temporadas) { capitulo ->
                    // La fila sigue desde este capítulo; la TV avanza sola de uno en uno.
                    val todos = estado.temporadas.flatMap { it.capitulos }
                    val inicio = todos.indexOf(capitulo)
                    cerrar()
                    modelo.verLista(todos.subList(inicio, minOf(todos.size, inicio + 60)), 0)
                }
            }
            OutlinedButton(onClick = cerrar, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Volver") }
        }
    }
}

@Composable
private fun Capitulos(temporadas: List<Temporada>, ver: (Elemento) -> Unit) {
    if (temporadas.isEmpty()) {
        Text("Esta serie todavía no tiene capítulos disponibles.", color = Tinta.suave)
        return
    }
    var elegida by rememberSaveable { mutableIntStateOf(0) }
    val temporada = temporadas[elegida.coerceIn(temporadas.indices)]
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (temporadas.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                temporadas.forEachIndexed { i, t ->
                    val activa = t == temporada
                    Box(Modifier.clip(CircleShape).background(if (activa) Tinta.lila.copy(.17f) else Tinta.realce)
                        .border(1.dp, if (activa) Tinta.lila.copy(.5f) else Tinta.filete, CircleShape)
                        .clickable { elegida = i }.heightIn(min = 40.dp).padding(horizontal = 16.dp),
                        Alignment.Center) {
                        Text(t.nombre, color = if (activa) Tinta.lila else Tinta.papel,
                            style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
            }
        } else {
            Text(temporada.nombre, style = MaterialTheme.typography.titleMedium)
        }
        Column {
            temporada.capitulos.forEach { capitulo ->
                Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { ver(capitulo) }
                    .heightIn(min = 64.dp).padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("E${capitulo.capitulo}", Modifier.widthIn(min = 34.dp), Tinta.suave,
                        fontFamily = GeistMono, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 1)
                    Column(Modifier.weight(1f)) {
                        Text(capitulo.nombre, style = MaterialTheme.typography.titleMedium, maxLines = 2,
                            overflow = TextOverflow.Ellipsis)
                        if (capitulo.duracion.isNotEmpty()) Text(capitulo.duracion, color = Tinta.suave,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Box(Modifier.size(32.dp).background(Tinta.realce, CircleShape), Alignment.Center) {
                        Icono(Simbolo.Play, Modifier.size(15.dp), Tinta.lila)
                    }
                }
                HorizontalDivider(color = Tinta.filete.copy(.45f))
            }
        }
    }
}
