package tv.kumikitv.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import tv.kumikitv.app.Modelo
import tv.kumikitv.app.datos.Tipo

/** Películas y series en una sola sección. */
@Composable
internal fun Cine(modelo: Modelo, compacto: Boolean, alDesplazar: (Boolean) -> Unit, alAbrirCuenta: () -> Unit) {
    val posiciones = rememberSaveableStateHolder()
    Row(Modifier.padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (tipo in listOf(Tipo.PELICULA, Tipo.SERIE)) {
            FilterChip(modelo.cine == tipo, { modelo.elegirCine(tipo) },
                { Text(if (tipo == Tipo.PELICULA) "Películas" else "Series") })
        }
    }
    posiciones.SaveableStateProvider(modelo.cine.name) {
        Column { Catalogo(modelo, modelo.cine, compacto, alDesplazar, alAbrirCuenta) }
    }
}
