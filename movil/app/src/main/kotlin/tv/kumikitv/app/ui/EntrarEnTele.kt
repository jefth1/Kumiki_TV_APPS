package tv.kumikitv.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import tv.kumikitv.app.BusquedaTele
import tv.kumikitv.app.BusquedaTele.Estado
import tv.kumikitv.app.datos.LARGO_CODIGO

/** Pasa la cuenta de este celular a una tele: se escriben los números que muestra la tele. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntrarEnTele(busqueda: BusquedaTele, pantallas: Int?, cerrar: () -> Unit) {
    LifecycleStartEffect(busqueda) {
        if (busqueda.estado != Estado.LISTO) busqueda.empezar()
        onStopOrDispose { if (busqueda.estado != Estado.LISTO) busqueda.parar() }
    }
    ModalBottomSheet(cerrar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Tinta.superficie, dragHandle = null) {
        PasosTele(busqueda.estado, busqueda.error, pantallas, busqueda::escribir, busqueda::olvidarError, busqueda::empezar, cerrar)
    }
}

@Composable
internal fun PasosTele(
    estado: Estado, error: String?, pantallas: Int?,
    escribir: (String) -> Unit, corregir: () -> Unit, buscarOtraVez: () -> Unit, cerrar: () -> Unit,
) {
    var codigo by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(14.dp)) {
        Text("Entrar en una tele", style = MaterialTheme.typography.titleLarge)
        when (estado) {
            Estado.BUSCANDO -> Text("Buscando tu tele… Abre kumikiTV en la tele.")
            Estado.TARDA -> {
                Text("No encontramos tu tele. Revisa que kumikiTV esté abierta en la tele y que los dos usen el mismo Wi-Fi.")
                Button(buscarOtraVez) { Text("Buscar otra vez") }
            }
            Estado.CODIGO, Estado.ENVIANDO -> {
                Text("Escribe los números que salen en la tele.")
                OutlinedTextField(codigo, { nuevo ->
                    codigo = nuevo.filter(Char::isDigit).take(LARGO_CODIGO)
                    corregir()
                    if (codigo.length == LARGO_CODIGO) escribir(codigo)
                }, label = { Text("Números de la tele") }, singleLine = true, readOnly = estado == Estado.ENVIANDO,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                if (estado == Estado.ENVIANDO) Text("Enviando…")
            }
            Estado.LISTO -> {
                Text("Listo. Tu tele está entrando a tu cuenta.")
                if (pantallas == 1) Text("Tu cuenta permite una pantalla a la vez: si ves algo en la tele, no podrás ver en el celular.")
                Button(cerrar) { Text("Cerrar") }
            }
        }
        error?.let { Text(it, color = Tinta.error) }
    }
}
