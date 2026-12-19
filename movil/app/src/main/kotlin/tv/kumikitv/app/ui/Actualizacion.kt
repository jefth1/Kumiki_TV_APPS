package tv.kumikitv.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import tv.kumikitv.app.Actualizador
import tv.kumikitv.app.Actualizador.Estado
import tv.kumikitv.app.Modelo
import tv.kumikitv.app.Renovacion

internal const val CONSERVAS = "Conservas tu sesión y lo que has visto."
internal const val CONFIRMAR = "Android te pedirá confirmar."

internal val Actualizador.esperando get() = estado == Estado.DESCARGANDO && pedida

internal val Actualizador.detalle: String get() = when (estado) {
    Estado.PENDIENTE -> CONFIRMAR
    Estado.DESCARGANDO -> "Descargando… $CONFIRMAR"
    Estado.LISTA -> "Lista para instalar. $CONFIRMAR"
    Estado.FALLO -> "No se pudo actualizar. Inténtalo otra vez."
}

internal val Renovacion?.texto: String get() = when (this) {
    null -> "Trae los canales, películas y series más recientes."
    Renovacion.EN_CURSO -> "Actualizando… Puedes seguir viendo."
    Renovacion.LISTA -> "Listo. Tu catálogo está al día."
    Renovacion.FALLO -> "No se actualizó todo. Revisa tu internet e inténtalo otra vez."
}

internal fun Modifier.anunciar() = semantics { liveRegion = LiveRegionMode.Polite }

@Composable
internal fun Descarga(actualizador: Actualizador) {
    if (actualizador.estado != Estado.DESCARGANDO) return
    Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(Tinta.filete)) {
            Spacer(Modifier.fillMaxHeight().fillMaxWidth(actualizador.avance).background(Tinta.lila, CircleShape))
        }
        Text("${(actualizador.avance * 100).toInt()} %", fontFamily = GeistMono, color = Tinta.lila,
            style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun AvisoVersion(actualizador: Actualizador, enPerfil: Boolean = false) {
    val version = actualizador.nueva ?: return
    val forma = MaterialTheme.shapes.medium
    val fondo = if (enPerfil) Modifier else Modifier.padding(horizontal = 18.dp)
        .background(Brush.linearGradient(listOf(Tinta.realce, Tinta.superficie)), forma)
        .border(1.dp, Tinta.filete, forma).padding(16.dp)
    Column(fondo.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Icono(Simbolo.Estrella, Modifier.size(18.dp), Tinta.lila)
            Text("Versión nueva de kumikiTV", Modifier.anunciar().semantics { heading() },
                style = MaterialTheme.typography.titleMedium)
        }
        if (enPerfil) {
            Text(version.nombre, color = Tinta.lila, fontFamily = GeistMono)
            version.novedades.filter { it.isNotBlank() }.forEach {
                Text("• $it", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Text(CONSERVAS, style = MaterialTheme.typography.bodyMedium)
        EstadoVersion(actualizador)
        val espera = actualizador.esperando
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            val apilar = enPerfil || maxWidth < 234.dp * LocalDensity.current.fontScale
            val ancho = if (apilar) Modifier.fillMaxWidth() else Modifier
            val boton = @Composable {
                Button(actualizador::actualizar, ancho.heightIn(min = 48.dp), enabled = !espera, shape = forma,
                    colors = ButtonDefaults.buttonColors(disabledContentColor = Tinta.suave)) {
                    Text(if (espera) "Actualizando…" else "Actualizar")
                }
            }
            val despues = @Composable {
                if (!enPerfil && !espera) TextButton(actualizador::posponer, ancho.heightIn(min = 48.dp)) {
                    Text("Ahora no")
                }
            }
            if (apilar) Column { boton(); despues() }
            else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { boton(); despues() }
        }
    }
}

@Composable
private fun EstadoVersion(actualizador: Actualizador, centrado: Boolean = false) {
    Text(actualizador.detalle, Modifier.anunciar(), textAlign = if (centrado) TextAlign.Center else TextAlign.Start,
        color = if (actualizador.estado == Estado.FALLO) Tinta.aviso else Tinta.suave,
        style = MaterialTheme.typography.bodyMedium)
    Descarga(actualizador)
}

@Composable
internal fun VersionAcceso(actualizador: Actualizador) {
    if (actualizador.nueva == null) return
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        HorizontalDivider(color = Tinta.filete)
        TextButton(actualizador::actualizar, Modifier.heightIn(min = 48.dp), enabled = !actualizador.esperando) {
            Text("Instalar versión nueva de kumikiTV", textAlign = TextAlign.Center)
        }
        EstadoVersion(actualizador, centrado = true)
    }
}

@Composable
internal fun AlDia(modelo: Modelo) {
    DisposableEffect(modelo) {
        modelo.actualizador.revisar()
        onDispose { modelo.olvidarRenovacion() }
    }
    val estado = modelo.renovacion
    val ocupado = estado == Renovacion.EN_CURSO
    Column(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(8.dp)) {
        HorizontalDivider(color = Tinta.filete)
        Text(estado.texto, Modifier.anunciar(), style = MaterialTheme.typography.bodyMedium,
            color = when (estado) {
                Renovacion.FALLO -> Tinta.aviso
                Renovacion.LISTA -> Tinta.lila
                else -> Tinta.suave
            })
        FilledTonalButton(modelo::actualizarCatalogo, Modifier.fillMaxWidth().heightIn(min = 48.dp),
            enabled = !ocupado, shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(10.dp),
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = Tinta.lila.copy(.14f),
                disabledContentColor = Tinta.suave)) {
            Icono(if (estado == Renovacion.LISTA) Simbolo.Listo else Simbolo.Reiniciar, Modifier.size(20.dp))
            Text("Actualizar catálogo", Modifier.padding(start = 8.dp))
        }
    }
}
