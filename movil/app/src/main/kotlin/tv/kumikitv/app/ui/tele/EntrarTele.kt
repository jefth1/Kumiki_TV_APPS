package tv.kumikitv.app.ui.tele

import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import tv.kumikitv.app.Actualizador
import tv.kumikitv.app.EsperaCelular
import tv.kumikitv.app.Pantalla
import tv.kumikitv.app.ui.*

@Composable
internal fun CampoTele(
    nombre: String, icono: Simbolo, texto: String, cambiar: (String) -> Unit, modifier: Modifier,
    tipo: KeyboardType = KeyboardType.Text, ocultar: Boolean = false, ocupado: Boolean = false,
    accion: ImeAction = ImeAction.Search, siguiente: () -> Unit = {},
) {
    val fuente = remember { MutableInteractionSource() }
    val teclado = LocalSoftwareKeyboardController.current
    val gestor = LocalFocusManager.current
    Enfocable(null, modifier, escala = 1.01f, nombre = nombre, fuente = fuente) { foco ->
        BasicTextField(texto, cambiar, Modifier.fillMaxWidth().background(Tinta.realce)
            .onPreviewKeyEvent {
                when (it.key) {
                    Key.DirectionUp, Key.DirectionDown -> {
                        if (it.type == KeyEventType.KeyDown) {
                            teclado?.hide()
                            gestor.moveFocus(if (it.key == Key.DirectionDown) FocusDirection.Down else FocusDirection.Up)
                        }
                        true
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (it.type == KeyEventType.KeyUp) teclado?.show()
                        true
                    }
                    else -> false
                }
            },
            interactionSource = fuente, readOnly = ocupado, singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Tinta.papel),
            cursorBrush = SolidColor(Tinta.lila),
            visualTransformation = if (ocultar) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = tipo, imeAction = accion,
                showKeyboardOnFocus = false),
            keyboardActions = KeyboardActions(onNext = { siguiente(); teclado?.show() },
                onGo = { teclado?.hide(); siguiente() }, onSearch = { teclado?.hide() }),
        ) { campo ->
            Row(Modifier.height(56.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Icono(icono, Modifier.size(21.dp), if (foco) Tinta.papel else Tinta.lila)
                Column(Modifier.weight(1f)) {
                    if (texto.isNotEmpty()) Text(nombre, color = Tinta.lila, fontSize = 14.sp, lineHeight = 17.sp)
                    Box {
                        if (texto.isEmpty()) Text(nombre, color = Tinta.suave)
                        campo()
                    }
                }
                if (foco && texto.isEmpty()) Text("OK para escribir", color = Tinta.lila, fontSize = 14.sp)
            }
        }
    }
}

/** Lo primero que se ofrece es el celular: con el control remoto, escribir un enlace y una contraseña cansa mucho. */
@Composable
internal fun EntrarTele(estado: Pantalla.Entrar, espera: EsperaCelular, actualizador: Actualizador, alEntrar: (String, String, String) -> Unit) {
    var aMano by rememberSaveable { mutableStateOf(false) }
    var errorDelFormulario by remember(estado) { mutableStateOf(false) }
    BackHandler(aMano && !estado.ocupado) {
        errorDelFormulario = estado.error != null
        aMano = false
    }
    if (aMano) EscribirDatos(estado, actualizador, alEntrar) else {
        LifecycleStartEffect(espera) { espera.empezar(); onStopOrDispose { espera.parar() } }
        ConCelular(if (errorDelFormulario) Pantalla.Entrar() else estado, espera.disponible, espera.codigo, actualizador) { aMano = true }
    }
}

@Composable
internal fun ConCelular(estado: Pantalla.Entrar, disponible: Boolean, codigo: String?, actualizador: Actualizador? = null, escribir: () -> Unit) {
    val boton = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; boton.enfocar() }
    val densidad = LocalDensity.current
    // El control no puede desplazar las instrucciones fuera del lienzo de la tele.
    CompositionLocalProvider(LocalDensity provides Density(densidad.density, densidad.fontScale.coerceIn(1f, 1.2f))) {
        Box(Modifier.fillMaxSize()) {
            Paisaje(Modifier.matchParentSize())
            Spacer(Modifier.matchParentSize().background(Brush.horizontalGradient(
                0f to Tinta.fondo, .51f to Tinta.fondo.copy(.87f), .68f to Color.Transparent)))
            if (actualizador != null) AccesoVersion(actualizador, boton)
            Column(Modifier.padding(horizontal = MARGEN, vertical = MARGEN_ALTO)
                .width(535.dp).fillMaxHeight().padding(vertical = 22.dp)) {
                Marca()
                Column(Modifier.weight(1f), Arrangement.spacedBy(18.dp, Alignment.CenterVertically)) {
                    when {
                        estado.ocupado -> {
                            TituloAcceso("Entrando a tu cuenta…")
                            Text("Ya recibimos tus datos del celular.", color = Tinta.suave, fontSize = 19.sp)
                        }
                        codigo != null -> {
                            Text("Escribe estos números en tu celular", style = MaterialTheme.typography.headlineMedium)
                            Text(codigo.chunked(3).joinToString(" "), color = Tinta.papel, fontFamily = GeistMono,
                                fontSize = with(LocalDensity.current) { 120.dp.toSp() }, lineHeight = 132.sp,
                                letterSpacing = 1.sp, maxLines = 1)
                        }
                        estado.error != null -> {
                            TituloAcceso("No pudimos entrar")
                            Text(estado.error, color = Tinta.error, fontSize = 20.sp, lineHeight = 28.sp)
                            Text(if (disponible) "Para volver a intentarlo, toca «Entrar en una tele» en tu celular."
                                else "Conecta esta tele al mismo Wi-Fi que tu celular.", fontSize = 19.sp, lineHeight = 27.sp)
                        }
                        !disponible -> {
                            TituloAcceso("Entra con tu celular")
                            Text("Conecta esta tele al mismo Wi-Fi que tu celular.",
                                fontSize = 20.sp, lineHeight = 28.sp)
                        }
                        else -> {
                            TituloAcceso("Entra con tu celular")
                            Paso(1) { append("Abre kumikiTV en tu celular.\nUsa el mismo Wi-Fi que la tele.") }
                            Paso(2) {
                                append("En ")
                                appendInlineContent("cuenta")
                                append(" Tu cuenta, toca ")
                                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("«Entrar en una tele».") }
                            }
                            Paso(3) { append("Copia en tu celular los 6 números de la tele.") }
                        }
                    }
                }
                Enfocable(escribir, Modifier.focusRequester(boton), MaterialTheme.shapes.medium) {
                    Row(Modifier.background(Tinta.superficie).padding(horizontal = 18.dp, vertical = 13.dp),
                        Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        Icono(Simbolo.Clave, Modifier.size(20.dp), Tinta.lila)
                        Text("Escribir mis datos", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun TituloAcceso(texto: String) {
    Text(texto, style = MaterialTheme.typography.headlineMedium, fontSize = 36.sp, lineHeight = 43.sp)
}

@Composable
private fun Paso(numero: Int, texto: AnnotatedString.Builder.() -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(30.dp).background(Tinta.lila, CircleShape), contentAlignment = Alignment.Center) {
            Text("$numero", fontWeight = FontWeight.Bold, color = Tinta.fondo, fontSize = 18.sp)
        }
        Text(buildAnnotatedString(texto), fontSize = 19.sp, lineHeight = 27.sp, inlineContent = mapOf(
            "cuenta" to InlineTextContent(Placeholder(1.3.em, 1.3.em, PlaceholderVerticalAlign.TextCenter)) {
                Icono(Simbolo.Cuenta, Modifier.fillMaxSize(), Tinta.lila)
            }
        ))
    }
}

@Composable
private fun EscribirDatos(estado: Pantalla.Entrar, actualizador: Actualizador, alEntrar: (String, String, String) -> Unit) {
    var servidor by remember { mutableStateOf("") }
    var usuario by rememberSaveable { mutableStateOf("") }
    var clave by remember { mutableStateOf("") }
    var ver by remember { mutableStateOf(false) }
    val sinCifrar = servidor.trim().startsWith("http://", ignoreCase = true)
    val campos = remember { List(3) { FocusRequester() } }
    val enviar = { if (!estado.ocupado) alEntrar(servidor, usuario, clave) }
    LaunchedEffect(Unit) { withFrameNanos { }; campos.first().enfocar() }
    Box(Modifier.fillMaxSize()) {
        Paisaje(Modifier.matchParentSize())
        Spacer(Modifier.matchParentSize().background(Brush.horizontalGradient(
            0f to Tinta.fondo, .45f to Tinta.fondo.copy(.73f), .68f to Color.Transparent)))
        AccesoVersion(actualizador, campos.first())
        Column(Modifier.imePadding().padding(horizontal = MARGEN, vertical = MARGEN_ALTO).width(428.dp)
            .fillMaxHeight().verticalScroll(rememberScrollState()),
            Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Marca()
                if (!estado.ocupado) Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icono(Simbolo.Volver, Modifier.size(19.dp), Tinta.lila)
                    Text("Atrás para usar tu celular", color = Tinta.lila, style = MaterialTheme.typography.titleMedium)
                }
            }
            Text("Entra a tu cuenta", style = MaterialTheme.typography.headlineMedium)
            Text("Escribe los datos que te dieron al activar tu cuenta.")
            CampoTele("Servidor o enlace", Simbolo.Enlace, servidor, { servidor = it },
                Modifier.focusRequester(campos[0]), KeyboardType.Uri, ocupado = estado.ocupado, accion = ImeAction.Next) { campos[1].enfocar() }
            CampoTele("Usuario", Simbolo.Cuenta, usuario, { usuario = it },
                Modifier.focusRequester(campos[1]), ocupado = estado.ocupado, accion = ImeAction.Next) { campos[2].enfocar() }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CampoTele("Contraseña", Simbolo.Clave, clave, { clave = it },
                    Modifier.weight(1f).focusRequester(campos[2]), KeyboardType.Password, !ver, estado.ocupado, ImeAction.Go, enviar)
                BotonTele(if (ver) "Ocultar" else "Ver", null) { ver = !ver }
            }
            if (sinCifrar) Text("Con este enlace, alguien en tu red podría ver tus datos. Evita el Wi-Fi público.",
                color = Tinta.aviso, style = MaterialTheme.typography.bodyMedium)
            estado.error?.let { Text(it, color = Tinta.error) }
            BotonTele(if (estado.ocupado) "Entrando…" else if (sinCifrar) "Entrar de todos modos" else "Entrar",
                Simbolo.Adelante, Modifier.fillMaxWidth(), activo = true, alPulsar = enviar)
        }
    }
}

@Composable
internal fun SinConexionTele(actualizador: Actualizador, reintentar: () -> Unit, salir: () -> Unit) {
    val primero = remember { FocusRequester() }
    val instalar = remember { FocusRequester() }
    val derecha = if (actualizador.nueva == null) Modifier else Modifier.focusProperties { right = instalar }
    LaunchedEffect(Unit) { withFrameNanos { }; primero.enfocar() }
    Box(Modifier.fillMaxSize()) {
        Paisaje(Modifier.matchParentSize())
        Spacer(Modifier.matchParentSize().background(Brush.horizontalGradient(
            0f to Tinta.fondo, .45f to Tinta.fondo.copy(.73f), .68f to Color.Transparent)))
        AccesoVersion(actualizador, primero, Modifier.focusRequester(instalar))
        Column(Modifier.align(Alignment.CenterStart).padding(MARGEN), Arrangement.spacedBy(16.dp)) {
            Marca()
            Text("No se pudo conectar", style = MaterialTheme.typography.headlineMedium)
            Text("Revisa tu internet e inténtalo otra vez.")
            BotonTele("Reintentar", Simbolo.Reiniciar, derecha.focusRequester(primero), alPulsar = reintentar)
            BotonTele("Entrar con otra cuenta", Simbolo.Cuenta, derecha, alPulsar = salir)
        }
    }
}


@Composable
private fun BoxScope.AccesoVersion(actualizador: Actualizador, volver: FocusRequester, modifier: Modifier = Modifier) {
    VersionTele(actualizador, volver, modifier.align(Alignment.TopEnd)
        .padding(horizontal = MARGEN, vertical = MARGEN_ALTO).width(300.dp), acceso = true)
}
