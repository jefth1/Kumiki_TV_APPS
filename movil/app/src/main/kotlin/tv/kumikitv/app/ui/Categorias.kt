package tv.kumikitv.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.kumikitv.app.Categoria
import tv.kumikitv.app.EstadoLista
import tv.kumikitv.app.datos.coincide
import tv.kumikitv.app.datos.normalizar
import java.text.NumberFormat
import java.util.Locale

@Composable
internal fun BotonCategorias(elegida: Categoria?, compacto: Boolean, abrir: () -> Unit) {
    val forma = MaterialTheme.shapes.medium
    val activo = elegida != null
    val tono = if (activo) Tinta.fondo else Tinta.lila
    Row(
        Modifier.widthIn(max = if (compacto) 52.dp else 150.dp).heightIn(min = 48.dp)
            .clip(forma).background(if (activo) Tinta.lila else Tinta.realce)
            .border(1.dp, if (activo) Tinta.lila else Tinta.filete, forma)
            .clickable(role = Role.Button, onClick = abrir)
            .semantics { contentDescription = elegida?.let { "Categorías, ${it.nombre}" } ?: "Categorías" }
            .padding(horizontal = if (compacto) 14.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!activo || compacto) Icono(Simbolo.Filtro, Modifier.size(20.dp), tono)
        if (!compacto) {
            Text(elegida?.nombre ?: "Categorías", Modifier.weight(1f, fill = false), color = tono,
                style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icono(Simbolo.Desplegar, Modifier.size(16.dp), tono)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PanelCategorias(
    lista: EstadoLista.Lista, elegida: Categoria?, cerrar: () -> Unit, elegir: (Categoria?) -> Unit,
) {
    val hoja = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var texto by rememberSaveable { mutableStateOf("") }
    val visibles = remember(lista.categorias, texto) {
        if (texto.isBlank()) lista.categorias
        else lista.categorias.filter { coincide(texto, normalizar(it.nombre)) }
    }
    ModalBottomSheet(
        onDismissRequest = cerrar, sheetState = hoja, containerColor = Tinta.superficie,
        dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = 580.dp).padding(horizontal = 18.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Categorías", style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = cerrar, modifier = Modifier.semantics { contentDescription = "Cerrar categorías" }) {
                    Icono(Simbolo.Cerrar, Modifier.size(22.dp))
                }
            }
            if (lista.categorias.size > 8) {
                Buscador("Buscar categoría", texto, { texto = it }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
            }
            LazyColumn(Modifier.selectableGroup().weight(1f, fill = false),
                contentPadding = PaddingValues(bottom = 16.dp)) {
                item {
                    Opcion("Todas las categorías", lista.elementos.size, elegida == null) { elegir(null) }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Tinta.filete)
                }
                items(visibles, key = { it.id }) { categoria ->
                    Opcion(categoria.nombre, categoria.elementos.size, elegida?.id == categoria.id) { elegir(categoria) }
                }
                if (visibles.isEmpty()) item {
                    Text("No se encontraron categorías.", Modifier.padding(16.dp), color = Tinta.suave)
                }
            }
        }
    }
}

@Composable
private fun Opcion(nombre: String, cantidad: Int, activa: Boolean, elegir: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(MaterialTheme.shapes.small)
            .background(if (activa) Tinta.lila.copy(.14f) else Color.Transparent)
            .selectable(activa, role = Role.RadioButton, onClick = elegir)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = activa, onClick = null)
        Text(nombre, Modifier.weight(1f), color = if (activa) Tinta.lila else Tinta.papel,
            style = MaterialTheme.typography.bodyLarge)
        val total = remember(cantidad) { NumberFormat.getIntegerInstance(Locale.US).format(cantidad) }
        Text(total, color = Tinta.suave, style = MaterialTheme.typography.bodySmall, fontFamily = GeistMono)
    }
}
