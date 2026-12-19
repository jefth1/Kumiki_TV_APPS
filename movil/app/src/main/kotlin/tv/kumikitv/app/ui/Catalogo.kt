package tv.kumikitv.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import tv.kumikitv.app.EstadoLista
import tv.kumikitv.app.Modelo
import tv.kumikitv.app.datos.Tipo

internal val Tipo.icono get() = when (this) {
    Tipo.VIVO -> Simbolo.Tv
    Tipo.PELICULA -> Simbolo.Cine
    Tipo.SERIE -> Simbolo.Series
}

private val Tipo.pista get() = when (this) {
    Tipo.VIVO -> "Buscar canal"
    Tipo.PELICULA -> "Buscar película"
    Tipo.SERIE -> "Buscar serie"
}

/** Buscador, categorías y resultados de un tipo. En canales es la sección completa. */
@Composable
internal fun Catalogo(
    modelo: Modelo, tipo: Tipo, compacto: Boolean, alDesplazar: (Boolean) -> Unit, alAbrirCuenta: () -> Unit,
) {
    val foco = LocalFocusManager.current
    var busqueda by rememberSaveable { mutableStateOf("") }
    var elegidaId by rememberSaveable { mutableStateOf<String?>(null) }
    var mostrarCategorias by remember { mutableStateOf(false) }
    val lista = modelo.listas[tipo]
    val lleno = lista as? EstadoLista.Lista
    val elegida = lleno?.categorias?.firstOrNull { it.id == elegidaId }
    BackHandler(busqueda.isNotEmpty()) { busqueda = ""; foco.clearFocus() }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val estrecho = maxWidth < 364.dp * LocalDensity.current.fontScale
        Row(Modifier.padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Buscador(tipo.pista, busqueda, { busqueda = it }, Modifier.weight(1f))
            if (!lleno?.categorias.isNullOrEmpty()) {
                Spacer(Modifier.width(8.dp))
                BotonCategorias(elegida, compacto || estrecho) {
                    foco.clearFocus()
                    mostrarCategorias = true
                }
            }
            if (compacto) BotonCuenta(alAbrirCuenta)
        }
    }
    when (lista) {
        null, EstadoLista.Cargando -> Cargando(tipo)
        is EstadoLista.Error -> Centro { Mensaje("No se pudo cargar esta sección.", "Reintentar") { modelo.cargar(tipo) } }
        is EstadoLista.Lista -> key(elegida?.id) {
            Resultados(tipo, elegida?.elementos ?: lista.elementos, busqueda, alDesplazar) {
                foco.clearFocus()
                modelo.abrir(it)
            }
        }
    }
    if (mostrarCategorias && lleno != null) {
        PanelCategorias(lleno, elegida, cerrar = { mostrarCategorias = false }) { categoria ->
            elegidaId = categoria?.id
            mostrarCategorias = false
        }
    }
}

@Composable
internal fun Buscador(pista: String, valor: String, cambiar: (String) -> Unit, modifier: Modifier) {
    val foco = LocalFocusManager.current
    BasicTextField(
        valor, cambiar, modifier.clip(MaterialTheme.shapes.medium)
            .background(Tinta.superficie).border(1.dp, Tinta.filete, MaterialTheme.shapes.medium),
        singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = Tinta.papel),
        cursorBrush = SolidColor(Tinta.lila),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { foco.clearFocus() }),
    ) { campo ->
        Row(Modifier.heightIn(min = 48.dp).padding(start = 14.dp, end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icono(Simbolo.Buscar, Modifier.size(22.dp), Tinta.suave)
            Box(Modifier.weight(1f)) {
                if (valor.isEmpty()) Text(pista, color = Tinta.suave,
                    style = if (LocalDensity.current.fontScale > 1.2f) MaterialTheme.typography.bodyMedium
                    else MaterialTheme.typography.bodyLarge)
                campo()
            }
            if (valor.isNotEmpty()) {
                if (LocalDensity.current.fontScale > 1.2f) {
                    IconButton({ cambiar("") }, Modifier.semantics { contentDescription = "Borrar" }) {
                        Icono(Simbolo.Cerrar, Modifier.size(18.dp))
                    }
                } else TextButton(onClick = { cambiar("") }) { Text("Borrar") }
            }
        }
    }
}
