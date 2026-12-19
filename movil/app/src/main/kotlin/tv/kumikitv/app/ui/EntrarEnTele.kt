package tv.kumikitv.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val conCampo = estado == Estado.CODIGO || estado == Estado.ENVIANDO
    val escala = LocalDensity.current.fontScale
    val compacto = conCampo && escala > 1.3f
    val listo = estado == Estado.LISTO
    val mensaje = when (estado) {
        Estado.BUSCANDO -> "Buscando tu tele…"
        Estado.TARDA -> error ?: "No encontramos tu tele."
        Estado.CODIGO -> "Escribe los 6 números de la tele."
        Estado.ENVIANDO -> "Enviando tu cuenta a la tele…"
        Estado.LISTO -> "Tu tele está entrando a tu cuenta."
    }
    val alto = if (compacto) 300.dp else 304.dp + 208.dp * (escala - 1f).coerceIn(0f, 1f)
    val desplazamiento = rememberScrollState()
    LaunchedEffect(conCampo, listo) { desplazamiento.scrollTo(0) }
    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(desplazamiento)
        .heightIn(min = alto).padding(horizontal = 20.dp, vertical = 16.dp),
        Arrangement.spacedBy(if (compacto) 10.dp else 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!compacto) {
                Box(Modifier.size(44.dp).background(Tinta.lila.copy(.13f), MaterialTheme.shapes.medium),
                    contentAlignment = Alignment.Center) {
                    Icono(if (listo) Simbolo.Listo else Simbolo.Tv, Modifier.size(26.dp), Tinta.lila)
                }
            }
            Text(when {
                compacto -> mensaje
                listo -> "¡Listo!"
                else -> "Entrar en una tele"
            }, Modifier.weight(1f).semantics {
                heading()
                if (compacto) liveRegion = LiveRegionMode.Polite
            },
                style = if (escala > 1.3f) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge)
            if (!listo) IconButton(cerrar, Modifier.semantics { contentDescription = "Cerrar" }) {
                Icono(Simbolo.Cerrar, Modifier.size(22.dp))
            }
        }
        if (!compacto) Text(mensaje, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = if (listo) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium)
        when (estado) {
            Estado.BUSCANDO, Estado.TARDA -> {
                Pista(Simbolo.Tv, "Abre kumikiTV en tu tele. Déjala en «Entra con tu celular».")
                Pista(Simbolo.Wifi, "Usa el mismo Wi-Fi en los dos.")
                Box(Modifier.fillMaxWidth().heightIn(min = 50.dp), contentAlignment = Alignment.Center) {
                    if (estado == Estado.TARDA) Accion("Buscar otra vez", buscarOtraVez)
                    else if (LocalAnimar.current) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            Estado.CODIGO, Estado.ENVIANDO -> CampoNumeros(estado == Estado.ENVIANDO, error, corregir, escribir)
            Estado.LISTO -> {
                if (pantallas == 1) Pista(Simbolo.Info, "Solo puedes ver en una pantalla a la vez, en la tele o en el celular.")
                Spacer(Modifier.weight(1f))
                Accion("Cerrar", cerrar)
            }
        }
    }
}

@Composable
private fun Pista(icono: Simbolo, texto: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icono(icono, Modifier.size(22.dp), Tinta.lila)
        Text(texto, color = Tinta.suave, style = if (LocalDensity.current.fontScale > 1.3f)
            MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun Accion(texto: String, hacer: () -> Unit) {
    Button(hacer, Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = MaterialTheme.shapes.medium) {
        Text(texto)
    }
}

@Composable
private fun CampoNumeros(enviando: Boolean, problema: String?, corregir: () -> Unit, escribir: (String) -> Unit) {
    var campo by remember { mutableStateOf(TextFieldValue()) }
    val foco = remember { FocusRequester() }
    val teclado = LocalSoftwareKeyboardController.current
    LaunchedEffect(enviando, problema) {
        if (!enviando) {
            if (problema != null) campo = campo.copy(selection = TextRange(0, campo.text.length))
            foco.requestFocus()
            teclado?.show()
        }
    }
    val tono = if (problema != null) Tinta.error else Tinta.lila
    val forma = MaterialTheme.shapes.medium
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val tamano = with(LocalDensity.current) { minOf(38.sp.toDp(), maxWidth / 6).toSp() }
        BasicTextField(campo, { nuevo ->
            val numeros = nuevo.text.filter { it in '0'..'9' }.take(LARGO_CODIGO)
            val cambio = campo.text != numeros
            campo = nuevo.copy(text = numeros)
            if (cambio) {
                corregir()
                if (numeros.length == LARGO_CODIGO) escribir(numeros)
            }
        }, Modifier.fillMaxWidth().focusRequester(foco)
            .semantics {
                contentDescription = "Números de la tele"
                if (problema != null) error(problema)
            }.background(Tinta.fondo, forma).border(2.dp, tono, forma),
            singleLine = true, readOnly = enviando, cursorBrush = SolidColor(tono),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
            textStyle = MaterialTheme.typography.headlineMedium.copy(color = Tinta.papel,
                fontFamily = GeistMono, fontSize = tamano, lineHeight = tamano * 1.2f,
                letterSpacing = tamano * .12f, textAlign = TextAlign.Center),
            visualTransformation = NumerosTele,
        ) { interior ->
            Box(Modifier.heightIn(min = 84.dp).padding(vertical = 12.dp), Alignment.Center) { interior() }
        }
    }
    val ayuda = when {
        problema != null && LocalDensity.current.fontScale > 1.3f -> problema.substringBefore(". ").trimEnd('.') + "."
        problema != null -> problema
        enviando -> "Espera un momento."
        else -> "Tu cuenta se envía al terminar."
    }
    Text(ayuda, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = if (problema != null) tono else Tinta.suave, style = MaterialTheme.typography.bodyMedium)
}

/** Los espacios y las rayas solo se dibujan. El teclado y el lector trabajan con los seis números. */
private object NumerosTele : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val mitad = LARGO_CODIGO / 2
        val visible = buildAnnotatedString {
            append(text.text.padEnd(LARGO_CODIGO, '–').chunked(mitad).joinToString(" "))
            addStyle(SpanStyle(color = Tinta.suave), text.length + if (text.length > mitad) 1 else 0, length)
        }
        return TransformedText(visible, object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = if (offset < mitad) offset else offset + 1
            override fun transformedToOriginal(offset: Int) = minOf(text.length, if (offset <= mitad) offset else offset - 1)
        })
    }
}
