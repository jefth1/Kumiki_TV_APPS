package tv.kumikitv.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.kumikitv.app.EstadoFicha
import tv.kumikitv.app.Modelo
import tv.kumikitv.app.datos.Elemento
import tv.kumikitv.app.datos.Ficha
import tv.kumikitv.app.datos.Historial
import tv.kumikitv.app.datos.Temporada
import tv.kumikitv.app.datos.Tipo

/** Ficha de una película o serie: de qué trata, qué tan buena es, su tráiler y desde dónde seguir. */
@Composable
internal fun PantallaFicha(modelo: Modelo, elemento: Elemento) {
    BackHandler(onBack = modelo::cerrarFicha)
    val contexto = LocalContext.current
    val estado = modelo.fichas[elemento.clave]
    val detalle = (estado as? EstadoFicha.Lista)?.detalle
    // Mientras llega la ficha ya se muestra lo que trae el catálogo.
    val ficha = detalle?.ficha ?: Ficha().con(elemento)
    val serie = elemento.tipo == Tipo.SERIE
    Surface(Modifier.fillMaxSize(), color = Tinta.fondo) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).safeDrawingPadding().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = modelo::cerrarFicha) { Text("Volver") }
                Spacer(Modifier.weight(1f))
                if (remember { Transmision.disponible(contexto) }) BotonTransmitir(conectado = Transmision.tv != null)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Arte(elemento, Modifier.width(106.dp).aspectRatio(2f / 3f))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(elemento.titulo, style = MaterialTheme.typography.titleLarge)
                    Text(listOf(elemento.anio.ifEmpty { ficha.estreno }, ficha.duracion, ficha.clasificacion)
                        .filter { it.isNotEmpty() }.joinToString(" · "), color = Tinta.suave)
                    ficha.calificacion?.let { Text("★ %.1f".format(java.util.Locale.US, it), color = Tinta.aviso) }
                    Text(ficha.genero, color = Tinta.suave)
                }
            }
            if (!serie) {
                val avance = modelo.historial.de(elemento)?.takeIf { !it.visto }
                Button(onClick = { modelo.verPelicula(elemento) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(if (avance != null) "Continuar" else "Ver película")
                }
                if (avance != null) OutlinedButton(onClick = { modelo.verPelicula(elemento, desdeElPrincipio = true) },
                    Modifier.fillMaxWidth()) { Text("Ver desde el principio") }
            } else {
                val toca = modelo.historial.siguienteDe(elemento)?.elemento ?: detalle?.capitulos?.firstOrNull()
                if (toca != null) Button(onClick = { modelo.verCapitulo(toca) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text("Ver T${toca.temporada} E${toca.capitulo}")
                }
            }
            OutlinedButton(onClick = {
                if (ficha.trailer.isNotEmpty()) modelo.verTrailer(elemento, ficha.trailer)
                else buscarTrailer(contexto, elemento.titulo, elemento.anio.ifEmpty { ficha.estreno })
            }, Modifier.fillMaxWidth()) { Text(if (ficha.trailer.isNotEmpty()) "Ver tráiler" else "Buscar tráiler en YouTube") }
            if (ficha.sinopsis.isNotEmpty()) Text(ficha.sinopsis, style = MaterialTheme.typography.bodyLarge)
            if (ficha.direccion.isNotEmpty()) Text("Dirección: ${ficha.direccion}", color = Tinta.suave)
            if (ficha.reparto.isNotEmpty()) Text("Reparto: ${ficha.reparto}", color = Tinta.suave)
            when (estado) {
                null, EstadoFicha.Cargando -> Text(if (serie) "Cargando capítulos…" else "Cargando la ficha…", color = Tinta.suave)
                is EstadoFicha.Error -> {
                    Text(estado.mensaje, color = Tinta.suave)
                    OutlinedButton(onClick = { modelo.cargarFicha(elemento, forzar = true) }) { Text("Reintentar") }
                }
                is EstadoFicha.Lista -> if (serie) Capitulos(estado.detalle.temporadas, modelo.historial, modelo::verCapitulo)
            }
        }
    }
}

@Composable
private fun Capitulos(temporadas: List<Temporada>, historial: Historial, ver: (Elemento) -> Unit) {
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
                    val avance = historial.de(capitulo)
                    if (avance != null) Text(if (avance.visto) "Visto" else "${(avance.fraccion * 100).toInt()} %", color = Tinta.lila)
                    Box(Modifier.size(32.dp).background(Tinta.realce, CircleShape), Alignment.Center) {
                        Icono(Simbolo.Play, Modifier.size(15.dp), Tinta.lila)
                    }
                }
                HorizontalDivider(color = Tinta.filete.copy(.45f))
            }
        }
    }
}
