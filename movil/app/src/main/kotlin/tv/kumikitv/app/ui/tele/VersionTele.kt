package tv.kumikitv.app.ui.tele

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.kumikitv.app.Actualizador
import tv.kumikitv.app.ui.*

@Composable
internal fun VersionTele(
    actualizador: Actualizador, volver: FocusRequester, modifier: Modifier = Modifier,
    aviso: Boolean = false, acceso: Boolean = false,
) {
    val version = actualizador.nueva
    var enfocada by remember { mutableStateOf(false) }
    if (version == null || aviso && actualizador.pospuesta) {
        if (enfocada) LaunchedEffect(Unit) { volver.enfocar(); enfocada = false }
        return
    }
    val espera = actualizador.esperando
    val fondo = if (aviso || acceso) Modifier.background(Tinta.superficie, MaterialTheme.shapes.medium)
        .padding(horizontal = 14.dp, vertical = 9.dp) else Modifier
    Row(modifier.then(fondo), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            if (!acceso) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icono(Simbolo.Estrella, Modifier.size(18.dp), Tinta.lila)
                    Text("Versión nueva de kumikiTV · ${version.nombre}", style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(CONSERVAS, style = MaterialTheme.typography.bodyMedium)
            }
            if (!aviso && !acceso) version.novedades.firstOrNull()?.let {
                Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(actualizador.detalle, Modifier.anunciar(), style = MaterialTheme.typography.bodyMedium,
                    color = if (actualizador.estado == Actualizador.Estado.FALLO) Tinta.aviso else Tinta.suave)
                if (aviso) Descarga(actualizador)
            }
            if (!aviso) Descarga(actualizador)
            if (!aviso) {
                BotonTele(when {
                    espera -> "Actualizando…"
                    acceso -> "Instalar versión nueva"
                    else -> "Actualizar"
                }, Simbolo.Adelante, Modifier.onFocusChanged { enfocada = it.hasFocus }
                    .focusProperties { left = volver }, activo = true, alPulsar = actualizador::actualizar)
            }
        }
        if (aviso) {
            Row(Modifier.onFocusChanged { enfocada = it.hasFocus }.focusProperties { down = volver }
                .focusGroup(), Arrangement.spacedBy(8.dp)) {
                BotonTele(if (espera) "Actualizando…" else "Actualizar", Simbolo.Adelante,
                    activo = true, alPulsar = actualizador::actualizar)
                if (!espera) BotonTele("Ahora no", null) {
                    volver.enfocar()
                    actualizador.posponer()
                }
            }
        }
    }
}
