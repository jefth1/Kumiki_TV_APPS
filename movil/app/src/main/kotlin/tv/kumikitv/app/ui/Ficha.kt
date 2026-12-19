package tv.kumikitv.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import tv.kumikitv.app.EstadoFicha
import tv.kumikitv.app.Modelo
import tv.kumikitv.app.datos.*

@Composable
internal fun PantallaFicha(modelo: Modelo, elemento: Elemento) {
    BackHandler(onBack = modelo::cerrarFicha)
    val estado = modelo.fichas[elemento.clave]
    val detalle = (estado as? EstadoFicha.Lista)?.detalle
    val ficha = (detalle?.ficha ?: Ficha()).con(elemento)
    val serie = elemento.tipo == Tipo.SERIE
    val historial = modelo.historial
    val siguiente = if (serie) historial.siguienteDe(elemento)?.elemento else null
    val temporadas = detalle?.temporadas.orEmpty()
    val toca = if (serie) siguiente ?: temporadas.firstOrNull()?.capitulos?.firstOrNull() else elemento
    val avance = toca?.let { historial.de(it) }?.takeIf { !it.visto && it.posicion > 0 }
    val animar = LocalAnimar.current
    val entrada = remember { Animatable(if (animar) 0f else 1f) }
    LaunchedEffect(animar) { if (animar) entrada.animateTo(1f, tween(165)) else entrada.snapTo(1f) }
    Surface(Modifier.fillMaxSize().graphicsLayer {
        alpha = entrada.value
        translationY = (1f - entrada.value) * 14.dp.toPx()
    }, color = Tinta.fondo) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            val horizontal = maxHeight < 500.dp && maxWidth > 560.dp
            val margenes = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
            val altoBarra = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + 56.dp
            val lista = rememberLazyListState()
            val espacio = if (horizontal) 12.dp else if (ficha.fondo.isEmpty()) 24.dp else 106.dp
            var elegida by rememberSaveable(elemento.clave, siguiente?.temporada) { mutableStateOf<Int?>(null) }
            val numero = elegida ?: siguiente?.temporada
            val temporada = temporadas.find { it.numero == numero } ?: temporadas.firstOrNull()
            val alcance = rememberCoroutineScope()
            val cargando = estado == null || estado is EstadoFicha.Cargando
            FondoFicha(ficha, horizontal, Modifier.fillMaxWidth().height(altoBarra + espacio + 177.dp)
                .graphicsLayer {
                    translationY = if (lista.firstVisibleItemIndex == 0) -lista.firstVisibleItemScrollOffset.toFloat()
                        else -size.height
                })
            LazyColumn(Modifier.fillMaxSize().padding(top = altoBarra).windowInsetsPadding(margenes).navigationBarsPadding(),
                state = lista, horizontalAlignment = Alignment.CenterHorizontally) {
                item("portada") {
                    Column(Modifier.widthIn(max = 720.dp).padding(horizontal = 18.dp)
                        .padding(top = espacio), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Portada(elemento, ficha, horizontal)
                        if (toca != null) AccionPrincipal(modelo, toca, avance)
                        AccionesSecundarias(modelo, elemento, ficha, avance?.elemento, cargando)
                        if (estado is EstadoFicha.Error) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (serie) "No se pudieron cargar los capítulos." else "No se pudo cargar la ficha.",
                                    Modifier.weight(1f), Tinta.suave, style = MaterialTheme.typography.bodyMedium)
                                TextButton({ modelo.cargarFicha(elemento, forzar = true) }) { Text("Reintentar") }
                            }
                        } else if (estado !is EstadoFicha.Lista) {
                            Text(if (serie) "Cargando capítulos…" else "Cargando la ficha…", color = Tinta.suave)
                        }
                        if (ficha.sinopsis.isNotBlank()) Sinopsis(ficha.sinopsis)
                        else if (estado is EstadoFicha.Lista) Text("Sin descripción por ahora.", color = Tinta.suave)
                        Creditos(ficha, serie)
                        if (serie && estado is EstadoFicha.Lista && temporada == null) {
                            Text("Esta serie todavía no tiene capítulos disponibles.", color = Tinta.suave)
                        }
                    }
                }
                if (temporada != null) {
                    stickyHeader("temporadas") {
                        Box(Modifier.fillMaxWidth().background(Tinta.fondo), contentAlignment = Alignment.Center) {
                            SelectorTemporadas(temporadas, temporada) {
                                elegida = it.numero
                                if (lista.firstVisibleItemIndex > 0) alcance.launch { lista.scrollToItem(1) }
                            }
                        }
                    }
                    items(temporada.capitulos, key = { it.clave }) { capitulo ->
                        Capitulo(capitulo, historial.de(capitulo), toca?.clave == capitulo.clave) {
                            modelo.verCapitulo(capitulo)
                        }
                    }
                }
                item { Spacer(Modifier.height(32.dp)) }
            }
            val desplazada by remember { derivedStateOf { lista.canScrollBackward } }
            Row(Modifier.fillMaxWidth().background(if (desplazada) Tinta.fondo else Color.Transparent)
                .windowInsetsPadding(margenes).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(horizontal = 12.dp).heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically) {
                BotonVolver(modelo::cerrarFicha)
                if (desplazada) {
                    Text(elemento.titulo, Modifier.weight(1f).padding(horizontal = 10.dp),
                        style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else Spacer(Modifier.weight(1f))
                TransmitirSiDisponible()
            }
        }
    }
}

@Composable
internal fun BotonVolver(volver: () -> Unit) {
    TextButton(volver, colors = ButtonDefaults.textButtonColors(
        containerColor = Tinta.fondo.copy(.8f), contentColor = Tinta.papel)) {
        Icono(Simbolo.Volver, Modifier.size(20.dp))
        Text("Volver", Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun FondoFicha(ficha: Ficha, horizontal: Boolean, modifier: Modifier) {
    Box(modifier.background(Brush.linearGradient(listOf(Tinta.realce, Color(0xFF483260), Tinta.fondo)))) {
        if (ficha.fondo.isNotBlank()) AsyncImage(ficha.fondo, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        if (horizontal) Spacer(Modifier.matchParentSize().background(Brush.horizontalGradient(
            listOf(Tinta.fondo, Tinta.fondo.copy(.82f), Color.Transparent))))
        Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to Tinta.fondo.copy(.7f), .25f to Color.Transparent, .48f to Tinta.fondo.copy(.84f), 1f to Tinta.fondo)))
    }
}

@Composable
private fun Portada(e: Elemento, ficha: Ficha, horizontal: Boolean) {
    val grande = LocalDensity.current.fontScale > 1.2f
    Row(Modifier.fillMaxWidth(), verticalAlignment = if (grande) Alignment.CenterVertically else Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        if (ficha.imagen.isNotBlank()) {
            Arte(e, Modifier.width(if (horizontal || grande) 82.dp else 104.dp).aspectRatio(2f / 3f)
                .border(1.dp, Tinta.papel.copy(.22f), MaterialTheme.shapes.small), ficha.imagen)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (e.tipo == Tipo.SERIE) "SERIE" else "PELÍCULA", color = Tinta.lila,
                fontFamily = GeistMono, style = MaterialTheme.typography.labelMedium, letterSpacing = 1.sp)
            Text(e.titulo, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium,
                fontSize = if (grande) 21.sp else 25.sp, lineHeight = if (grande) 24.sp else 28.sp)
            val datos = listOf(e.anio.ifBlank { ficha.estreno }, ficha.duracion.replace(' ', '\u00a0'), ficha.clasificacion)
                .filter { it.isNotBlank() }.joinToString("  ·  ")
            if (datos.isNotEmpty()) Text(datos, style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ficha.calificacion?.let { Calificacion(it, Modifier.align(Alignment.CenterVertically)) }
                if (ficha.genero.isNotBlank()) Text(ficha.genero, color = Tinta.suave, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun AccionPrincipal(modelo: Modelo, toca: Elemento, avance: Avance?) {
    val verbo = if (avance != null) "Continuar" else "Ver"
    val texto = when {
        toca.episodio -> "$verbo T${toca.temporada} E${toca.capitulo}"
        avance != null -> verbo
        else -> "Ver película"
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (avance != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) { Progreso(avance) }
                Text(avance.restante, style = MaterialTheme.typography.labelMedium, color = Tinta.suave)
            }
        }
        Button({
            if (toca.episodio) modelo.verCapitulo(toca) else modelo.verPelicula(toca)
        }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = MaterialTheme.shapes.medium) {
            Icono(Simbolo.Play, Modifier.size(19.dp))
            Text(texto, Modifier.padding(start = 9.dp), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun AccionesSecundarias(modelo: Modelo, e: Elemento, ficha: Ficha, pendiente: Elemento?, cargando: Boolean) {
    if (cargando && pendiente == null) return
    val contexto = LocalContext.current
    val buscar = ficha.trailer.isBlank()
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (pendiente != null) TextButton({
            if (pendiente.episodio) modelo.verCapitulo(pendiente, true) else modelo.verPelicula(e, true)
        }, Modifier.heightIn(min = 48.dp)) {
            Icono(Simbolo.Reiniciar, Modifier.size(17.dp))
            Text("Ver desde el principio", Modifier.padding(start = 6.dp))
        }
        if (!cargando) FilledTonalButton({
            if (buscar) buscarTrailer(contexto, e.titulo, e.anio.ifEmpty { ficha.estreno })
            else modelo.verTrailer(e, ficha.trailer)
        }, Modifier.heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(12.dp)) {
            Icono(if (buscar) Simbolo.Buscar else Simbolo.Cine, Modifier.size(18.dp))
            Text(if (buscar) "Buscar tráiler en YouTube" else "Ver tráiler", Modifier.padding(start = 7.dp))
        }
    }
}

@Composable
private fun Sinopsis(texto: String) {
    var completa by rememberSaveable { mutableStateOf(false) }
    var larga by remember(texto) { mutableStateOf(false) }
    Column {
        Text(texto, maxLines = if (completa) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!completa) larga = it.hasVisualOverflow })
        if (completa || larga) TextButton({ completa = !completa }, contentPadding = PaddingValues(0.dp)) {
            Text(if (completa) "Leer menos" else "Leer más")
        }
    }
}

@Composable
private fun Creditos(ficha: Ficha, serie: Boolean) {
    if (ficha.direccion.isBlank() && ficha.reparto.isBlank() && ficha.pais.isBlank()) return
    var abiertos by rememberSaveable { mutableStateOf(!serie) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (serie) Row(Modifier.fillMaxWidth().clickable { abiertos = !abiertos }.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Más información", Modifier.weight(1f), color = Tinta.lila, style = MaterialTheme.typography.labelLarge)
            Icono(Simbolo.Desplegar, Modifier.size(18.dp).graphicsLayer { rotationZ = if (abiertos) 180f else 0f }, Tinta.lila)
        }
        if (abiertos) {
            HorizontalDivider(color = Tinta.filete)
            for ((titulo, dato) in listOf("Dirección" to ficha.direccion, "Reparto" to ficha.reparto, "País" to ficha.pais)) {
                if (dato.isNotBlank()) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(titulo, Modifier.fillMaxWidth(.32f), color = Tinta.suave, style = MaterialTheme.typography.bodyMedium)
                    Text(dato, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun SelectorTemporadas(temporadas: List<Temporada>, activa: Temporada, elegir: (Temporada) -> Unit) {
    val fila = rememberLazyListState(initialFirstVisibleItemIndex = temporadas.indexOf(activa))
    LazyRow(Modifier.widthIn(max = 720.dp).fillMaxWidth().selectableGroup(), state = fila,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(temporadas, key = { it.numero }) { t ->
            val seleccionada = t.numero == activa.numero
            Box(Modifier.clip(MaterialTheme.shapes.small).background(if (seleccionada) Tinta.lila else Tinta.realce)
                .selectable(seleccionada, role = Role.Tab) { elegir(t) }
                .heightIn(min = 48.dp).padding(horizontal = 14.dp), Alignment.Center) {
                Text(if (t.numero == 0) "Especiales" else "Temporada ${t.numero}", color = if (seleccionada) Tinta.fondo else Tinta.papel,
                    style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun Capitulo(e: Elemento, avance: Avance?, actual: Boolean, ver: () -> Unit) {
    Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
            .background(if (actual) Tinta.realce else Color.Transparent)
            .clickable(role = Role.Button, onClickLabel = "Ver capítulo", onClick = ver)
            .heightIn(min = 70.dp).padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("E${e.capitulo}", color = if (actual) Tinta.lila else Tinta.suave,
                fontFamily = GeistMono, fontSize = 13.sp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(e.nombre, style = MaterialTheme.typography.titleMedium)
                val estado = when {
                    avance?.visto == true -> "Visto"
                    avance != null -> avance.restante
                    actual -> "Empieza aquí"
                    else -> ""
                }
                val datos = listOf(estado, e.duracion).filter { it.isNotBlank() }.joinToString("  ·  ")
                if (datos.isNotEmpty()) Text(datos, color = if (actual) Tinta.lila else Tinta.suave,
                    style = MaterialTheme.typography.bodySmall)
                if (avance != null && !avance.visto) Progreso(avance)
            }
            Icono(if (avance?.visto == true) Simbolo.Listo else Simbolo.Play, Modifier.size(18.dp), Tinta.lila)
        }
        HorizontalDivider(color = Tinta.filete.copy(.5f))
    }
}
