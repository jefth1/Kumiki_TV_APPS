package tv.kumikitv.app.ui.tele

import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val foco by fuente.collectIsFocusedAsState()
    val teclado = LocalSoftwareKeyboardController.current
    val gestor = LocalFocusManager.current
    Enfocable(null, modifier, escala = 1.01f, nombre = nombre, fuente = fuente) {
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
internal fun EntrarTele(estado: Pantalla.Entrar, espera: EsperaCelular, alEntrar: (String, String, String) -> Unit) {
    var aMano by rememberSaveable { mutableStateOf(false) }
    BackHandler(aMano && !estado.ocupado) { aMano = false }
    if (aMano) EscribirDatos(estado, alEntrar) else {
        LifecycleStartEffect(espera) { espera.empezar(); onStopOrDispose { espera.parar() } }
        ConCelular(estado, espera.disponible, espera.codigo) { aMano = true }
    }
}

@Composable
internal fun ConCelular(estado: Pantalla.Entrar, disponible: Boolean, codigo: String?, escribir: () -> Unit) {
    val boton = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; boton.enfocar() }
    Column(Modifier.fillMaxSize().padding(horizontal = MARGEN, vertical = MARGEN_ALTO), Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        Marca()
        Text("Entra con tu celular", style = MaterialTheme.typography.headlineMedium)
        if (estado.ocupado) Text("Entrando…")
        else if (codigo != null) {
            Text("Escribe estos números en tu celular")
            Text(codigo.chunked(3).joinToString(" "), fontFamily = GeistMono, fontSize = 64.sp)
        } else if (disponible) {
            Text("1. Abre kumikiTV en tu celular, en este mismo Wi-Fi.")
            Text("2. Toca tu cuenta y luego «Entrar en una tele».")
            Text("3. Escribe ahí los números que salgan aquí.")
        } else Text("Conecta esta tele al mismo Wi-Fi que tu celular.")
        estado.error?.let { Text(it, color = Tinta.error) }
        BotonTele("Escribir mis datos", Simbolo.Clave, Modifier.focusRequester(boton), alPulsar = escribir)
    }
}

@Composable
private fun EscribirDatos(estado: Pantalla.Entrar, alEntrar: (String, String, String) -> Unit) {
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
        Column(Modifier.imePadding().padding(horizontal = MARGEN, vertical = MARGEN_ALTO).width(428.dp)
            .fillMaxHeight().verticalScroll(rememberScrollState()),
            Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
            Marca()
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
internal fun SinConexionTele(reintentar: () -> Unit, salir: () -> Unit) {
    val primero = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; primero.enfocar() }
    Box(Modifier.fillMaxSize()) {
        Paisaje(Modifier.matchParentSize())
        Spacer(Modifier.matchParentSize().background(Brush.horizontalGradient(
            0f to Tinta.fondo, .45f to Tinta.fondo.copy(.73f), .68f to Color.Transparent)))
        Column(Modifier.align(Alignment.CenterStart).padding(MARGEN), Arrangement.spacedBy(16.dp)) {
            Marca()
            Text("No se pudo conectar", style = MaterialTheme.typography.headlineMedium)
            Text("Revisa tu internet e inténtalo otra vez.")
            BotonTele("Reintentar", Simbolo.Reiniciar, Modifier.focusRequester(primero), alPulsar = reintentar)
            BotonTele("Entrar con otra cuenta", Simbolo.Cuenta, alPulsar = salir)
        }
    }
}
