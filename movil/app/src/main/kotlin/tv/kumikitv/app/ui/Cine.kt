package tv.kumikitv.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import tv.kumikitv.app.Modelo
import tv.kumikitv.app.datos.Tipo

@Composable
internal fun Cine(modelo: Modelo, compacto: Boolean, alDesplazar: (Boolean) -> Unit, alAbrirCuenta: () -> Unit) {
    val posiciones = rememberSaveableStateHolder()
    val foco = LocalFocusManager.current
    val pendientes = modelo.historial.seguirViendo
    var aMedias by remember(pendientes.isEmpty()) { mutableStateOf(false) }
    val mostrarPendientes = aMedias && pendientes.isNotEmpty()
    val densidad = LocalDensity.current
    val teclado = WindowInsets.ime.getBottom(densidad) > 0
    if (!teclado) Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).selectableGroup().clip(MaterialTheme.shapes.medium).background(Tinta.superficie)
            .height(IntrinsicSize.Min)) {
            val tipos = if (pendientes.isEmpty()) listOf(Tipo.PELICULA, Tipo.SERIE) else listOf(Tipo.PELICULA, Tipo.SERIE, null)
            for (tipo in tipos) {
                val activo = if (mostrarPendientes) tipo == null else modelo.cine == tipo
                Box(Modifier.weight(if (tipo == Tipo.SERIE) .8f else 1f).fillMaxHeight().heightIn(min = 48.dp)
                    .selectable(activo, role = Role.Tab) {
                        foco.clearFocus()
                        aMedias = tipo == null
                        if (tipo != null) modelo.elegirCine(tipo)
                    }.padding(4.dp).clip(MaterialTheme.shapes.small)
                    .then(if (activo) Modifier.background(Tinta.lila) else Modifier),
                    contentAlignment = Alignment.Center) {
                    Text(when (tipo) {
                        Tipo.PELICULA -> "Películas"
                        Tipo.SERIE -> "Series"
                        else -> "A medias"
                    }, textAlign = TextAlign.Center,
                        style = if (densidad.fontScale > 1.25f) MaterialTheme.typography.labelMedium
                        else MaterialTheme.typography.labelLarge,
                        color = if (activo) Tinta.fondo else Tinta.suave)
                }
            }
        }
        if (compacto) {
            TransmitirSiDisponible()
            BotonCuenta(alAbrirCuenta)
        }
    }
    posiciones.SaveableStateProvider(if (mostrarPendientes) "pendientes" else modelo.cine.name) {
        if (mostrarPendientes) {
            LazyVerticalGrid(GridCells.Adaptive(288.dp), contentPadding = PaddingValues(18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(pendientes, key = { it.grupo }) { Pendiente(it, modelo, Modifier.fillMaxWidth()) }
            }
        } else Column { Catalogo(modelo, modelo.cine, false, alDesplazar, alAbrirCuenta) }
    }
}
