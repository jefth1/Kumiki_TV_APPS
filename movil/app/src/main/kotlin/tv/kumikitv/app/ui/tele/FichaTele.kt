package tv.kumikitv.app.ui.tele

import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
    LaunchedEffect(toca == null) { withFrameNanos { }; principal.enfocar() }

    Box(Modifier.fillMaxSize().background(Tinta.fondo)) {
        if (ficha.fondo.isNotBlank()) AsyncImage(ficha.fondo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Spacer(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Tinta.fondo, Tinta.fondo.copy(.86f), Tinta.fondo.copy(.35f)))))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = MARGEN_ALTO), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            item("datos") {
                Row(Modifier.padding(horizontal = MARGEN), Arrangement.spacedBy(28.dp)) {
                    Arte(elemento, Modifier.width(170.dp).aspectRatio(2f / 3f), ficha.imagen)
                    Column(Modifier.widthIn(max = 560.dp), Arrangement.spacedBy(10.dp)) {
                        Text(elemento.titulo, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ficha.calificacion?.let { Calificacion(it) }
                            Text(listOf(elemento.anio.ifBlank { ficha.estreno }, ficha.duracion, ficha.clasificacion, ficha.genero)
                                .filter { it.isNotBlank() }.joinToString("  ·  "), color = Tinta.suave)
                        }
                        Text(ficha.sinopsis.ifBlank { if (detalle == null) "Cargando…" else "Sin descripción por ahora." }, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        if (ficha.reparto.isNotBlank()) Text("Con ${ficha.reparto}", color = Tinta.suave, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (avance != null) Progreso(avance)
                        Row(Modifier.focusGroup(), Arrangement.spacedBy(10.dp)) {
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
                                if (toca == null) Modifier.focusRequester(principal) else Modifier) { modelo.cargarFicha(elemento, forzar = true) }
                        }
                    }
                }
            }
            if (temporadas.isNotEmpty()) item("capitulos") {
                var elegida by rememberSaveable { mutableStateOf<Int?>(null) }
                val temporada = temporadas.find { it.numero == (elegida ?: toca?.temporada) } ?: temporadas.first()
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (temporadas.size > 1) Fila("Temporadas", temporadas, { it.numero }, temporadas.indexOf(temporada)) { t, m ->
                        BotonTele(if (t.numero == 0) "Especiales" else "Temporada ${t.numero}", null, m, t === temporada) { elegida = t.numero }
                    }
                    key(temporada.numero) {
                        Fila("Capítulos", temporada.capitulos, { it.clave }, temporada.capitulos.indexOfFirst { it.clave == toca?.clave }) { capitulo, m ->
                            val visto = historial.de(capitulo)
                            Enfocable({ modelo.verCapitulo(capitulo) }, m.width(230.dp)) { foco ->
                                Column(Modifier.fillMaxWidth().background(if (foco) Tinta.realce else Tinta.superficie).padding(14.dp), Arrangement.spacedBy(6.dp)) {
                                    Text("E${capitulo.capitulo}", color = Tinta.lila, fontFamily = GeistMono)
                                    Text(capitulo.nombre, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(if (visto?.visto == true) "Visto" else visto?.restante ?: capitulo.duracion, color = Tinta.suave, style = MaterialTheme.typography.bodySmall)
                                    if (visto != null && !visto.visto) Progreso(visto)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
