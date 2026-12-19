package tv.kumikitv.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import tv.kumikitv.app.datos.Elemento
import tv.kumikitv.app.datos.Tipo
import tv.kumikitv.app.datos.coincide

@Composable
private fun columnas(tipo: Tipo) = GridCells.Adaptive(if (tipo == Tipo.VIVO) 320.dp else 101.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.28f))

@Composable
internal fun Cargando(tipo: Tipo) {
    LazyVerticalGrid(columnas(tipo), Modifier.fillMaxSize().graphicsLayer { alpha = .7f },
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
                if (consulta.isEmpty()) "Por ahora no hay nada en esta sección." else "No hay resultados para «$consulta».",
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
internal fun Canal(canal: Elemento, abrir: () -> Unit) {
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
internal val Elemento.titulo get() = nombre.replace(anioFinal, "").ifBlank { nombre }
internal val Elemento.anio get() = anioFinal.find(nombre)?.groupValues?.get(1) ?: estreno

@Composable
internal fun Cartel(elemento: Elemento, abrir: () -> Unit) {
    Column(Modifier.clip(MaterialTheme.shapes.small).clickable(onClick = abrir),
        verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Box {
            Arte(elemento, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
            elemento.calificacion?.let { nota ->
                Calificacion(nota, Modifier.align(Alignment.BottomStart).padding(6.dp)
                    .background(Tinta.fondo.copy(.9f), CircleShape).padding(horizontal = 7.dp, vertical = 3.dp))
            }
        }
        Column {
            Text(elemento.titulo, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium,
                lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (elemento.anio.isNotEmpty()) Text(elemento.anio, style = MaterialTheme.typography.bodySmall, color = Tinta.suave)
        }
    }
}

@Composable
internal fun Calificacion(nota: Float, modifier: Modifier = Modifier) {
    val texto = "%.1f".format(java.util.Locale.US, nota)
    Row(modifier.clearAndSetSemantics { contentDescription = "Calificación $texto de 10" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icono(Simbolo.Estrella, Modifier.size(14.dp), Tinta.aviso)
        Text(texto, style = MaterialTheme.typography.labelMedium, fontFamily = GeistMono, color = Tinta.papel)
    }
}

@Composable
internal fun Arte(elemento: Elemento, modifier: Modifier, url: String = elemento.imagen) {
    val canal = elemento.tipo == Tipo.VIVO
    val acento = when ((elemento.id.hashCode() and Int.MAX_VALUE) % 4) {
        0 -> Color(0xFF5D4361)
        1 -> Color(0xFF284C68)
        2 -> Color(0xFF4F417D)
        else -> Color(0xFF374B78)
    }
    var cargada by remember(url) { mutableStateOf(false) }
    Box(modifier.clip(MaterialTheme.shapes.small)
        .background(Brush.linearGradient(listOf(if (cargada) Tinta.realce else acento, Tinta.superficie))), Alignment.Center) {
        if (!cargada) Icono(elemento.tipo.icono, Modifier.size(if (canal) 23.dp else 34.dp), Tinta.lila)
        if (url.isNotEmpty()) {
            val opacidad by animateFloatAsState(if (cargada) 1f else 0f, tween(if (LocalAnimar.current) 150 else 0), label = "Portada")
            AsyncImage(
                model = url, contentDescription = null,
                modifier = Modifier.fillMaxSize().padding(if (canal) 4.dp else 0.dp).graphicsLayer { alpha = opacidad },
                contentScale = if (canal) ContentScale.Fit else ContentScale.Crop,
                onSuccess = { cargada = true },
            )
        }
    }
}
