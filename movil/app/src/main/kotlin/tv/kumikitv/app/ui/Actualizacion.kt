package tv.kumikitv.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import tv.kumikitv.app.Actualizador
import tv.kumikitv.app.Actualizador.Estado
import tv.kumikitv.app.Modelo
import tv.kumikitv.app.Renovacion

/** Qué decir de la versión nueva. Null cuando no hay nada más que el botón. */
internal val Actualizador.detalle: String? get() = when (estado) {
    Estado.PENDIENTE, Estado.LISTA -> null
    Estado.DESCARGANDO -> "Descargando… ${(avance * 100).toInt()} %"
    Estado.FALLO -> "No se pudo descargar. Revisa tu internet e inténtalo otra vez."
}

internal val Renovacion?.texto: String? get() = when (this) {
    null -> null
    Renovacion.EN_CURSO -> "Actualizando canales, películas y series…"
    Renovacion.LISTA -> "Listo. Ya tienes lo más nuevo."
    Renovacion.FALLO -> "No se pudo actualizar todo. Revisa tu internet e inténtalo otra vez."
}

/** Aviso de versión nueva en el celular. No tapa nada: se puede seguir usando la app. */
@Composable
internal fun AvisoVersion(actualizador: Actualizador, modifier: Modifier = Modifier, posponer: (() -> Unit)? = actualizador::posponer) {
    val version = actualizador.nueva ?: return
    Column(modifier.fillMaxWidth().background(Tinta.realce, MaterialTheme.shapes.medium).padding(16.dp), Arrangement.spacedBy(8.dp)) {
        Text("Hay una versión nueva de kumikiTV", style = MaterialTheme.typography.titleMedium)
        Text("Versión ${version.nombre}", color = Tinta.lila)
        version.novedades.take(3).forEach { Text("· $it", color = Tinta.suave) }
        actualizador.detalle?.let { Text(it, color = if (actualizador.estado == Estado.FALLO) Tinta.aviso else Tinta.suave) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(actualizador::actualizar, enabled = actualizador.estado != Estado.DESCARGANDO) { Text("Actualizar") }
            if (posponer != null) TextButton(posponer) { Text("Ahora no") }
        }
    }
}

/** En el perfil: traer el catálogo otra vez y, si hay, la versión nueva de la app. */
@Composable
internal fun AlDia(modelo: Modelo) {
    DisposableEffect(Unit) { modelo.actualizador.revisar(); onDispose { modelo.olvidarRenovacion() } }
    AvisoVersion(modelo.actualizador, posponer = null)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Button(modelo::actualizarCatalogo, Modifier.fillMaxWidth(), enabled = modelo.renovacion != Renovacion.EN_CURSO) { Text("Actualizar catálogo") }
        modelo.renovacion.texto?.let { Text(it, color = if (modelo.renovacion == Renovacion.FALLO) Tinta.aviso else Tinta.suave) }
    }
}
