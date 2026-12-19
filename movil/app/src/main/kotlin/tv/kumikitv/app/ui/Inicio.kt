package tv.kumikitv.app.ui

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.kumikitv.app.EstadoLista
import tv.kumikitv.app.Modelo
import tv.kumikitv.app.Seccion
import tv.kumikitv.app.datos.Avance
import tv.kumikitv.app.datos.Tipo

@Composable
internal fun Inicio(modelo: Modelo, compacto: Boolean, alDesplazar: (Boolean) -> Unit, cuenta: () -> Unit) {
    val historial = modelo.historial
    val pendientes = historial.seguirViendo
    val lista = rememberLazyListState()
    LaunchedEffect(lista) { snapshotFlow { lista.isScrollInProgress }.collect(alDesplazar) }
    DisposableEffect(Unit) { onDispose { alDesplazar(false) } }
    val escala = LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
    LazyColumn(Modifier.fillMaxSize(), state = lista, contentPadding = PaddingValues(bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (compacto) item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Marca()
                BotonCuenta(cuenta)
            }
        }
        if (modelo.aviso != null) item("cuenta") { AvisoCuenta(modelo) }
        item("version") {
            val actualizador = modelo.actualizador
            val mostrar = actualizador.nueva != null && !actualizador.pospuesta
            val animar = LocalAnimar.current
            AnimatedVisibility(mostrar,
                enter = if (animar) expandVertically(expandFrom = Alignment.Top) + fadeIn() else EnterTransition.None,
                exit = if (animar) shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut() else ExitTransition.None) {
                AvisoVersion(actualizador)
            }
        }
        if (pendientes.isNotEmpty()) item("pendientes") {
            Column {
                TituloFila("Seguir viendo")
                BoxWithConstraints {
                    val ancho = minOf(356.dp * escala, maxWidth - if (pendientes.size == 1) 36.dp else 56.dp)
                    val fila = rememberLazyListState()
                    LazyRow(state = fila, contentPadding = PaddingValues(horizontal = 18.dp),
                        flingBehavior = rememberSnapFlingBehavior(fila, SnapPosition.Start),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(pendientes, key = { it.grupo }) {
                            Pendiente(it, modelo, Modifier.width(ancho))
                        }
                    }
                }
            }
        }
        if (historial.canales.isNotEmpty()) item("recientes") {
            Column {
                TituloFila("Canales recientes") { modelo.irA(Seccion.VIVO) }
                LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(historial.canales, key = { it.id }) { canal ->
                        Column(Modifier.width(104.dp * escala).clip(MaterialTheme.shapes.small)
                            .clickable { modelo.abrir(canal) }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Arte(canal, Modifier.fillMaxWidth().height(64.dp))
                            Text(canal.nombre, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
        if (pendientes.isEmpty() && historial.canales.isEmpty()) item("bienvenida") {
            Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("¿Qué quieres ver?", style = MaterialTheme.typography.headlineMedium)
                Text("Aquí podrás retomar tus películas y series.",
                    color = Tinta.suave, style = MaterialTheme.typography.bodyMedium)
                Button({ modelo.irA(Seccion.VIVO) }, Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = MaterialTheme.shapes.medium) {
                    Icono(Simbolo.Tv, Modifier.size(21.dp))
                    Text("Ver TV en vivo", Modifier.padding(start = 10.dp))
                }
                FilledTonalButton({ modelo.irA(Seccion.CINE) }, Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = MaterialTheme.shapes.medium) {
                    Icono(Simbolo.Cine, Modifier.size(21.dp))
                    Text("Ver películas y series", Modifier.padding(start = 10.dp))
                }
            }
        }
        for (tipo in Tipo.entries) {
            val estado = modelo.listas[tipo]
            val nombre = when (tipo) {
                Tipo.VIVO -> "los canales"
                Tipo.PELICULA -> "las películas"
                Tipo.SERIE -> "las series"
            }
            when (estado) {
                null -> Unit
                EstadoLista.Cargando -> item(tipo) {
                    Text("Cargando $nombre…", Modifier.padding(18.dp), Tinta.suave, style = MaterialTheme.typography.bodyMedium)
                }
                is EstadoLista.Error -> item(tipo) {
                    Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("No se pudieron cargar $nombre.", Modifier.weight(1f), Tinta.suave,
                            style = MaterialTheme.typography.bodyMedium)
                        TextButton({ modelo.cargar(tipo) }) { Text("Reintentar") }
                    }
                }
                is EstadoLista.Lista -> if (tipo != Tipo.VIVO && estado.novedades.isNotEmpty()) item(tipo) {
                    Column {
                        TituloFila(if (tipo == Tipo.PELICULA) "Películas nuevas" else "Series con novedades") {
                            modelo.elegirCine(tipo)
                        }
                        LazyRow(contentPadding = PaddingValues(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(estado.novedades, key = { it.id }) { e ->
                                Box(Modifier.width(116.dp * escala)) { Cartel(e) { modelo.abrir(e) } }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TituloFila(titulo: String, abrir: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().then(if (abrir == null) Modifier else Modifier.clickable(onClick = abrir))
        .heightIn(min = 48.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(titulo, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge,
            fontSize = if (abrir == null) 24.sp else 20.sp)
        if (abrir != null) Icono(Simbolo.Adelante, Modifier.size(20.dp), Tinta.lila)
    }
}

internal val Avance.restante get() = when {
    posicion == 0L -> "Siguiente capítulo"
    duracion <= 0 -> "Minuto ${posicion / 60_000 + 1}"
    minutosRestantes == 0 -> "Menos de 1 min"
    minutosRestantes == 1 -> "Queda 1 min"
    else -> "Quedan $minutosRestantes min"
}

@Composable
internal fun Progreso(avance: Avance) {
    if (avance.duracion <= 0 || avance.posicion <= 0) return
    Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Tinta.suave.copy(.32f))
        .semantics { progressBarRangeInfo = ProgressBarRangeInfo(avance.fraccion, 0f..1f) }) {
        Spacer(Modifier.fillMaxHeight().fillMaxWidth(avance.fraccion).background(Tinta.lila, CircleShape))
    }
}

@Composable
internal fun Pendiente(avance: Avance, modelo: Modelo, modifier: Modifier) {
    val e = avance.elemento
    val titulo = if (e.episodio) e.serie else e.titulo
    var opciones by remember { mutableStateOf(false) }
    val grande = LocalDensity.current.fontScale > 1.2f
    Row(modifier.clip(MaterialTheme.shapes.medium)
        .background(Brush.linearGradient(listOf(Tinta.realce, Tinta.superficie)))
        .border(1.dp, Tinta.filete, MaterialTheme.shapes.medium)
        .clickable(role = Role.Button, onClickLabel = "Continuar") { modelo.retomar(avance) }
        .padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Arte(e, Modifier.fillMaxWidth(if (grande) .27f else .32f).aspectRatio(2f / 3f),
            e.serieImagen.ifBlank { e.imagen })
        Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleMedium, fontSize = 18.sp, lineHeight = 21.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text((if (e.episodio) "T${e.temporada} E${e.capitulo}  ·  " else "") + avance.restante,
                color = Tinta.suave, style = MaterialTheme.typography.bodySmall)
            Progreso(avance)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).heightIn(min = 40.dp).background(Tinta.lila, CircleShape)
                    .padding(horizontal = 6.dp), Arrangement.Center, Alignment.CenterVertically) {
                    Icono(Simbolo.Play, Modifier.size(if (grande) 22.dp else 16.dp), Tinta.fondo)
                    if (!grande) Text("Continuar", Modifier.padding(start = 5.dp), color = Tinta.fondo,
                        style = MaterialTheme.typography.labelLarge)
                }
                Box {
                    IconButton({ opciones = true }, Modifier.semantics { contentDescription = "Opciones de $titulo" }) {
                        Icono(Simbolo.Mas, Modifier.size(24.dp))
                    }
                    DropdownMenu(opciones, { opciones = false }, containerColor = Tinta.realce) {
                        DropdownMenuItem({ Text("Ver ficha") }, { opciones = false; modelo.abrir(e) },
                            leadingIcon = { Icono(Simbolo.Info, Modifier.size(20.dp)) })
                        DropdownMenuItem({ Text("Quitar de Seguir viendo") }, { opciones = false; modelo.quitarDeSeguirViendo(avance) },
                            leadingIcon = { Icono(Simbolo.Cerrar, Modifier.size(20.dp)) })
                    }
                }
            }
        }
    }
}
