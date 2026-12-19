package tv.kumikitv.app.ui.tele

import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import tv.kumikitv.app.*
import tv.kumikitv.app.datos.*
import tv.kumikitv.app.ui.*

@Composable
internal fun FichaTele(modelo: Modelo, elemento: Elemento) {
    BackHandler(onBack = modelo::cerrarFicha)
    val contexto = LocalContext.current
    val estado = modelo.fichas[elemento.clave]
    val detalle = (estado as? EstadoFicha.Lista)?.detalle
    val ficha = (detalle?.ficha ?: Ficha()).con(elemento)
    val serie = elemento.tipo == Tipo.SERIE
    val historial = modelo.historial
    val temporadas = detalle?.temporadas.orEmpty()
    val siguiente = if (serie) historial.siguienteDe(elemento)?.elemento else null
    val toca = if (serie) siguiente ?: temporadas.firstOrNull()?.capitulos?.firstOrNull() else elemento
    val avance = toca?.let(historial::de)?.takeIf { !it.visto && it.posicion > 0 }
    val principal = remember { FocusRequester() }
    val cargando = estado == null || estado is EstadoFicha.Cargando
    LaunchedEffect(toca == null, cargando && toca == null) { withFrameNanos { }; principal.enfocar() }

    Box(Modifier.fillMaxSize().background(Tinta.fondo)) {
        if (ficha.fondo.isNotBlank()) AsyncImage(ficha.fondo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Spacer(Modifier.matchParentSize().background(Brush.linearGradient(listOf(Tinta.fondo, Tinta.filete, Tinta.realce))))
        Spacer(Modifier.fillMaxSize().background(Brush.horizontalGradient(
            0f to Tinta.fondo, .70f to Tinta.fondo.copy(.87f), 1f to Tinta.fondo.copy(.08f))))
        Spacer(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color.Transparent, .55f to Tinta.fondo.copy(if (serie) .85f else .25f), 1f to Tinta.fondo)))
        Column(Modifier.fillMaxSize().padding(horizontal = MARGEN, vertical = MARGEN_ALTO),
            verticalArrangement = Arrangement.spacedBy(10.dp, if (serie) Alignment.Top else Alignment.CenterVertically)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column(Modifier.width(626.dp), Arrangement.spacedBy(if (serie) 6.dp else 10.dp)) {
                    if (!serie) Rotulo("PELÍCULA")
                    Text(elemento.titulo, style = MaterialTheme.typography.headlineMedium,
                        fontSize = if (serie) 29.sp else 36.sp, lineHeight = if (serie) 32.sp else 40.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val datos = listOf(elemento.anio.ifBlank { ficha.estreno }, ficha.duracion, ficha.clasificacion, ficha.genero)
                        .filter { it.isNotBlank() }.joinToString("  ·  ")
                    if (datos.isNotEmpty() || ficha.calificacion != null) Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        ficha.calificacion?.let { Nota(it) }
                        Text(datos, color = Tinta.lila, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (ficha.sinopsis.isNotBlank()) Text(ficha.sinopsis, maxLines = if (serie) 2 else 5,
                        lineHeight = 22.sp, overflow = TextOverflow.Ellipsis)
                    if (ficha.reparto.isNotBlank()) Text("Con ${ficha.reparto}", color = Tinta.suave,
                        maxLines = if (serie) 1 else 2, overflow = TextOverflow.Ellipsis)
                    when {
                        cargando -> Text(if (serie) "Cargando capítulos…" else "Cargando ficha…", color = Tinta.suave)
                        estado is EstadoFicha.Error -> Text(if (serie) "No se pudieron cargar los capítulos." else "No se pudo cargar la ficha.", color = Tinta.aviso)
                        serie && temporadas.isEmpty() -> Text("Todavía no hay capítulos disponibles.", color = Tinta.suave)
                    }
                    if (avance != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.width(240.dp)) { Progreso(avance) }
                        Text(avance.restante, color = Tinta.lila, style = MaterialTheme.typography.titleMedium)
                    }
                    Row(Modifier.focusGroup(), Arrangement.spacedBy(8.dp)) {
                        if (toca != null) BotonTele(
                            (if (avance != null) "Continuar" else "Ver") + if (toca.episodio) " T${toca.temporada} E${toca.capitulo}" else "",
                            Simbolo.Play, Modifier.focusRequester(principal), activo = true,
                        ) { if (toca.episodio) modelo.verCapitulo(toca) else modelo.verPelicula(toca) }
                        if (avance != null && toca != null) BotonTele("Desde el principio", Simbolo.Reiniciar) {
                            if (toca.episodio) modelo.verCapitulo(toca, true) else modelo.verPelicula(toca, true)
                        }
                        if (ficha.trailer.isNotBlank()) BotonTele("Tráiler", Simbolo.Cine) {
                            // Muchas cajas no traen el componente que muestra páginas web: ahí se abre en la app de YouTube.
                            if (contexto.packageManager.hasSystemFeature(PackageManager.FEATURE_WEBVIEW)) modelo.verTrailer(elemento, ficha.trailer)
                            else abrirEnYoutube(contexto, ficha.trailer)
                        }
                        if (estado is EstadoFicha.Error) BotonTele("Reintentar", Simbolo.Reiniciar,
                            if (toca == null) Modifier.focusRequester(principal) else Modifier) {
                            principal.enfocar()
                            modelo.cargarFicha(elemento, forzar = true)
                        }
                        if (toca == null && estado !is EstadoFicha.Error) BotonTele("Volver", Simbolo.Volver,
                            Modifier.focusRequester(principal), alPulsar = modelo::cerrarFicha)
                    }
                }
                if (ficha.imagen.isNotBlank()) Arte(elemento, Modifier.width(if (serie) 139.dp else 198.dp)
                    .aspectRatio(2f / 3f), ficha.imagen)
            }
            if (temporadas.isNotEmpty()) {
                var elegida by rememberSaveable { mutableStateOf<Int?>(null) }
                val temporada = temporadas.find { it.numero == (elegida ?: toca?.temporada) } ?: temporadas.first()
                HorizontalDivider(color = Tinta.filete)
                if (temporadas.size > 1) Fila("", temporadas, { it.numero }, temporadas.indexOf(temporada)) { t, m ->
                    BotonTele(if (t.numero == 0) "Especiales" else "Temporada ${t.numero}", null, m, t === temporada, plano = true) { elegida = t.numero }
                }
                key(temporada.numero) {
                    val capitulos = temporada.capitulos
                    val primero = remember { FocusRequester() }
                    val inicio = capitulos.indexOfFirst { it.clave == toca?.clave }.coerceAtLeast(0)
                    Text("Capítulos   ·   ${capitulos.size}", style = MaterialTheme.typography.titleMedium, color = Tinta.lila)
                    LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize().focusRestorer(primero).focusGroup(),
                        state = rememberLazyGridState(inicio - inicio % 3),
                        verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(capitulos, key = { _, e -> e.clave }) { i, e ->
                            val visto = historial.de(e)
                            Enfocable({ modelo.verCapitulo(e) }, if (i == inicio) Modifier.focusRequester(primero) else Modifier) { foco ->
                                Column(Modifier.fillMaxWidth().height(104.dp).background(if (foco) Tinta.papel else Tinta.superficie)
                                    .padding(12.dp), Arrangement.spacedBy(5.dp)) {
                                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                        Text("E${e.capitulo}", color = if (foco) Tinta.realce else Tinta.lila, fontFamily = GeistMono)
                                        Text(if (visto?.visto == true) "Visto" else visto?.restante ?: e.duracion,
                                            color = if (foco) Tinta.realce else Tinta.suave)
                                    }
                                    Text(e.nombre, style = MaterialTheme.typography.titleMedium, maxLines = 2, lineHeight = 19.sp,
                                        color = if (foco) Tinta.fondo else Tinta.papel, overflow = TextOverflow.Ellipsis)
                                    if (visto != null && !visto.visto && visto.duracion > 0 && visto.posicion > 0) {
                                        Box(Modifier.fillMaxWidth().height(4.dp).background(if (foco) Tinta.suave else Tinta.filete)) {
                                            Spacer(Modifier.fillMaxWidth(visto.fraccion).fillMaxHeight()
                                                .background(if (foco) Tinta.fondo else Tinta.lila))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TrailerTele(modelo: Modelo, trailer: Trailer) {
    BackHandler(onBack = modelo::cerrarTrailer)
    val contexto = LocalContext.current
    val volver = remember { FocusRequester() }
    var estado by remember(trailer) { mutableStateOf(EstadoVideo.CARGANDO) }
    LaunchedEffect(estado) { withFrameNanos { }; volver.enfocar() }
    Column(Modifier.fillMaxSize().background(Tinta.fondo).padding(horizontal = MARGEN, vertical = MARGEN_ALTO),
        Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            BotonTele("Volver", Simbolo.Volver, Modifier.focusRequester(volver), alPulsar = modelo::cerrarTrailer)
            Text(trailer.titulo, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Rotulo("TRÁILER")
        }
        Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
            if (estado != EstadoVideo.FALLO) VideoYoutube(trailer.video, Modifier.fillMaxSize(),
                alListo = { estado = EstadoVideo.LISTO }, alFallar = { estado = EstadoVideo.FALLO }, alTerminar = modelo::cerrarTrailer)
            if (estado == EstadoVideo.CARGANDO) Text("Cargando tráiler…")
            if (estado == EstadoVideo.FALLO) Column(verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No se pudo reproducir el tráiler aquí.")
                BotonTele("Abrir en YouTube", Simbolo.Cine) { abrirEnYoutube(contexto, trailer.video) }
            }
        }
    }
}
