package tv.kumikitv.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import tv.kumikitv.app.Actualizador
import tv.kumikitv.app.Modelo
import tv.kumikitv.app.Pantalla
import tv.kumikitv.app.esTele
import tv.kumikitv.app.ui.tele.Capa
import tv.kumikitv.app.ui.tele.EntrarTele
import tv.kumikitv.app.ui.tele.SinConexionTele
import tv.kumikitv.app.ui.tele.FichaTele
import tv.kumikitv.app.ui.tele.PrincipalTele
import tv.kumikitv.app.ui.tele.ReproductorTele
import tv.kumikitv.app.ui.tele.TrailerTele

@Composable
fun App(modelo: Modelo) {
    val contexto = LocalContext.current
    val tele = remember { esTele(contexto) }
    var iniciar by rememberSaveable { mutableStateOf(true) }
    val entrada = remember { Animatable(if (iniciar) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (iniciar) {
            entrada.animateTo(1f, tween(1050))
            iniciar = false
        }
    }
    Surface(Modifier.fillMaxSize(), color = Tinta.fondo) {
        // Con el video abierto el catálogo queda debajo, quieto: no se anima lo que no se ve.
        CompositionLocalProvider(LocalAnimar provides (LocalAnimar.current && modelo.viendo == null && modelo.detalle == null && modelo.trailer == null)) {
        Box(Modifier.fillMaxSize().tapado(modelo.viendo != null || modelo.detalle != null || modelo.trailer != null)) {
        AnimatedContent(
            targetState = if (iniciar) Pantalla.Cargando else modelo.pantalla,
            contentKey = { it::class },
            transitionSpec = {
                (fadeIn(tween(370, 80)) + slideInVertically(tween(400)) { it / 32 })
                    .togetherWith(fadeOut(tween(220)))
            }, label = "Acceso",
        ) { pantalla ->
            when (pantalla) {
                Pantalla.Cargando -> {
                    if (tele) CompositionLocalProvider(LocalAnimar provides false) { Bienvenida(entrada) } else Bienvenida(entrada)
                    if (!iniciar) Box(Modifier.fillMaxSize().safeDrawingPadding().padding(bottom = 48.dp),
                        contentAlignment = Alignment.BottomCenter) {
                        if (tele) Text("Conectando…") else CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.dp)
                    }
                }
                is Pantalla.Entrar -> if (tele) EntrarTele(pantalla, modelo.espera, modelo.actualizador, modelo::entrar) else Entrar(pantalla, modelo.actualizador, modelo::entrar)
                is Pantalla.SinConexion -> if (tele) SinConexionTele(modelo.actualizador, modelo::reanudar, modelo::salir) else SinConexion(pantalla, modelo)
                Pantalla.Catalogo -> if (tele) Capa(modelo.viendo == null && modelo.detalle == null && modelo.trailer == null) { PrincipalTele(modelo) }
                    else Principal(modelo)
            }
        }
        }
        }
        if (modelo.pantalla == Pantalla.Catalogo) modelo.detalle?.let {
            Box(Modifier.fillMaxSize().tapado(modelo.viendo != null || modelo.trailer != null)) {
                if (tele) Capa(modelo.viendo == null && modelo.trailer == null) { key(it.clave) { FichaTele(modelo, it) } }
                else PantallaFicha(modelo, it)
            }
        }
        modelo.trailer?.let { if (tele) TrailerTele(modelo, it) else PantallaTrailer(modelo, it) }
        modelo.viendo?.let { elemento ->
            if (tele) ReproductorTele(modelo, elemento) else {
                BackHandler(onBack = modelo::cerrarVideo)
                Reproductor(modelo, elemento)
            }
        }
    }
}

/** Lo que queda debajo de otra pantalla sigue vivo, pero el lector de pantalla no lo anuncia. */
private fun Modifier.tapado(si: Boolean) = if (si) clearAndSetSemantics {} else this

@Composable
internal fun SinConexion(pantalla: Pantalla.SinConexion, modelo: Modelo) = Centro {
    Marca()
    Mensaje(pantalla.mensaje, "Reintentar", modelo::reanudar)
    TextButton(onClick = modelo::salir) { Text("Entrar con otra cuenta") }
    VersionAcceso(modelo.actualizador)
}

@Composable
internal fun Centro(contenido: @Composable () -> Unit) = Column(
    Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) { contenido() }

@Composable
fun Mensaje(texto: String, boton: String, alPulsar: () -> Unit) {
    Text(texto, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
    Button(onClick = alPulsar) { Text(boton) }
}

@Composable
private fun Entrar(estado: Pantalla.Entrar, actualizador: Actualizador, alEntrar: (String, String, String) -> Unit) {
    var servidor by rememberSaveable { mutableStateOf("") }
    var usuario by rememberSaveable { mutableStateOf("") }
    // Sin rememberSaveable: la contraseña no debe escribirse en el estado guardado del sistema.
    var clave by remember { mutableStateOf("") }
    var verClave by remember { mutableStateOf(false) }
    val sinCifrar = servidor.trim().startsWith("http://", ignoreCase = true)
    val enviar = { alEntrar(servidor, usuario, clave) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val alto = minOf(maxWidth * .95f, maxHeight * .40f)
        Column(
            Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth().height(alto)) {
                Noche(Modifier.fillMaxSize())
                Box(Modifier.safeDrawingPadding().padding(start = 24.dp, top = 16.dp)) { Marca() }
            }
            Column(
                Modifier.widthIn(max = 464.dp).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Entra a kumikiTV", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Escribe los datos que te dieron al activar tu cuenta.",
                    color = Tinta.suave, style = MaterialTheme.typography.bodyLarge,
                )
                OutlinedTextField(
                    servidor, { servidor = it }, Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    leadingIcon = { Icono(Simbolo.Enlace, Modifier.size(21.dp)) },
                    label = { Text("Servidor o enlace") }, singleLine = true, enabled = !estado.ocupado,
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next,
                    ),
                )
                OutlinedTextField(
                    usuario, { usuario = it }, Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    leadingIcon = { Icono(Simbolo.Cuenta, Modifier.size(21.dp)) },
                    label = { Text("Usuario") }, singleLine = true, enabled = !estado.ocupado,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
                )
                OutlinedTextField(
                    clave, { clave = it }, Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    leadingIcon = { Icono(Simbolo.Clave, Modifier.size(21.dp)) },
                    label = { Text("Contraseña") }, singleLine = true, enabled = !estado.ocupado,
                    visualTransformation = if (verClave) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        TextButton(onClick = { verClave = !verClave }) { Text(if (verClave) "Ocultar" else "Ver") }
                    },
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Go,
                    ),
                    keyboardActions = KeyboardActions(onGo = { enviar() }),
                )
                if (sinCifrar) {
                    Text(
                        "Este servidor no protege la conexión: alguien en tu misma red podría ver tu usuario y contraseña. Evita el Wi-Fi público.",
                        color = Tinta.aviso, style = MaterialTheme.typography.bodyMedium,
                    )
                }
                estado.error?.let { Text(it, color = Tinta.error, style = MaterialTheme.typography.bodyLarge) }
                Button(onClick = enviar, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = MaterialTheme.shapes.medium, enabled = !estado.ocupado) {
                    Text(if (estado.ocupado) "Entrando…" else if (sinCifrar) "Entrar de todos modos" else "Entrar")
                }
                VersionAcceso(actualizador)
            }
        }
    }
}
