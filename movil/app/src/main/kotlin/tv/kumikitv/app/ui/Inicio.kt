package tv.kumikitv.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.kumikitv.app.EstadoLista
import tv.kumikitv.app.Modelo
import tv.kumikitv.app.Seccion
import tv.kumikitv.app.datos.Avance
import tv.kumikitv.app.datos.Elemento
import tv.kumikitv.app.datos.Tipo

/** Lo que se estaba viendo, los últimos canales y lo nuevo del proveedor. */
@Composable
internal fun Inicio(modelo: Modelo) {
    val historial = modelo.historial
    val peliculas = (modelo.listas[Tipo.PELICULA] as? EstadoLista.Lista)?.novedades.orEmpty()
    val series = (modelo.listas[Tipo.SERIE] as? EstadoLista.Lista)?.novedades.orEmpty()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
        if (historial.seguirViendo.isNotEmpty()) item {
            Fila("Seguir viendo") {
                items(historial.seguirViendo, key = { it.grupo }) { Pendiente(it, modelo) }
            }
        }
        if (historial.canales.isNotEmpty()) item {
            Fila("Canales recientes") {
                items(historial.canales, key = { it.id }) { canal ->
                    Column(Modifier.width(92.dp).clickable { modelo.abrir(canal) }) {
                        Arte(canal, Modifier.fillMaxWidth().height(62.dp))
                        Text(canal.nombre, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (historial.seguirViendo.isEmpty() && historial.canales.isEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Aquí aparecerá lo que dejes a medias, para seguir justo donde te quedaste.", color = Tinta.suave)
                Button(onClick = { modelo.irA(Seccion.VIVO) }) { Text("Ver TV en vivo") }
                OutlinedButton(onClick = { modelo.irA(Seccion.CINE) }) { Text("Ver películas y series") }
            }
        }
        if (peliculas.isNotEmpty()) item { Nuevos("Películas nuevas", peliculas, modelo) }
        if (series.isNotEmpty()) item { Nuevos("Series con novedades", series, modelo) }
    }
}

@Composable
private fun Fila(titulo: String, contenido: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(titulo, style = MaterialTheme.typography.titleLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), content = contenido)
    }
}

@Composable
private fun Nuevos(titulo: String, lista: List<Elemento>, modelo: Modelo) = Fila(titulo) {
    items(lista, key = { it.id }) { e -> Box(Modifier.width(112.dp)) { Cartel(e) { modelo.abrir(e) } } }
}

@Composable
private fun Pendiente(avance: Avance, modelo: Modelo) {
    val e = avance.elemento
    Column(Modifier.width(220.dp).clickable { modelo.retomar(avance) }) {
        Arte(e, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        LinearProgressIndicator({ avance.fraccion }, Modifier.fillMaxWidth())
        Text(if (e.episodio) e.serie else e.titulo, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (e.episodio) "T${e.temporada} E${e.capitulo}" else "Quedan ${avance.minutosRestantes} min", color = Tinta.suave)
        Row {
            TextButton(onClick = { modelo.abrir(e) }) { Text("Ver ficha") }
            TextButton(onClick = { modelo.quitarDeSeguirViendo(avance) }) { Text("Quitar") }
        }
    }
}
