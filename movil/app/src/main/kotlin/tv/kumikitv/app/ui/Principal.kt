package tv.kumikitv.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.kumikitv.app.EstadoLista
import tv.kumikitv.app.Modelo
import tv.kumikitv.app.Seccion
import tv.kumikitv.app.datos.Tipo
import java.text.NumberFormat
import java.util.Locale

internal val Seccion.titulo get() = when (this) {
    Seccion.INICIO -> "Inicio"
    Seccion.VIVO -> "TV en vivo"
    Seccion.CINE -> "Películas y series"
}

private val Seccion.icono get() = when (this) {
    Seccion.INICIO -> Simbolo.Casa
    Seccion.VIVO -> Simbolo.Tv
    Seccion.CINE -> Simbolo.Cine
}

/** Armazón de la app: cabecera, la sección elegida, lo que va en la TV y el menú. */
@Composable
internal fun Principal(modelo: Modelo) {
    val seccion = modelo.seccion
    val foco = LocalFocusManager.current
    val posiciones = rememberSaveableStateHolder()
    var cuenta by rememberSaveable { mutableStateOf(false) }
    // Mientras se desliza la lista, las colas de los gatos se detienen: todo el dibujo va para la lista.
    var desplazando by remember { mutableStateOf(false) }
    BackHandler(seccion != Seccion.INICIO) { modelo.irA(Seccion.INICIO) }
    BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
        val teclado = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val compacto = maxHeight < 540.dp || teclado
        Column(Modifier.fillMaxSize()) {
            if (!compacto) {
                CompositionLocalProvider(LocalAnimar provides (LocalAnimar.current && !desplazando)) {
                    Cabecera(seccion, cantidad(modelo)) { cuenta = true }
                }
            }
            if (compacto) Spacer(Modifier.windowInsetsTopHeight(WindowInsets.safeDrawing))
            Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                if (seccion != Seccion.INICIO) AvisoCuenta(modelo)
                val animar = LocalAnimar.current
                val entrada = remember(seccion) { Animatable(if (animar) .55f else 1f) }
                LaunchedEffect(seccion, animar) {
                    if (animar) entrada.animateTo(1f, tween(145)) else entrada.snapTo(1f)
                }
                posiciones.SaveableStateProvider(seccion.name) {
                    Column(Modifier.fillMaxSize().graphicsLayer { alpha = entrada.value }) {
                        when (seccion) {
                            Seccion.INICIO -> Inicio(modelo, compacto, { desplazando = it }) { cuenta = true }
                            Seccion.VIVO -> Catalogo(modelo, Tipo.VIVO, compacto, { desplazando = it }) { cuenta = true }
                            Seccion.CINE -> Cine(modelo, compacto, { desplazando = it }) { cuenta = true }
                        }
                    }
                }
            }
            val r = modelo.reproduccion
            if (!teclado && r.enTv != null && modelo.viendo == null && r.actual != null) {
                BarraTv(modelo)
            }
            if (!teclado) Navegacion(seccion) {
                foco.clearFocus()
                if (it != seccion) modelo.irA(it)
            }
        }
    }
    if (cuenta) Perfil(modelo) { cuenta = false }
    modelo.busquedaTele?.let { EntrarEnTele(it, modelo.cuenta?.conexionesMax, modelo::cerrarEntrarEnTele) }
}

@Composable
internal fun AvisoCuenta(modelo: Modelo) {
    val aviso = modelo.aviso ?: return
    val margen = Modifier.padding(horizontal = 18.dp)
    val boton = @Composable {
        TextButton(onClick = modelo::cerrarAviso, Modifier.heightIn(min = 48.dp)) { Text("Entendido") }
    }
    if (LocalDensity.current.fontScale > 1.3f) {
        Column(margen, horizontalAlignment = Alignment.End) {
            Text(aviso, color = Tinta.aviso, style = MaterialTheme.typography.bodyMedium)
            boton()
        }
    } else Row(margen, verticalAlignment = Alignment.CenterVertically) {
        Text(aviso, Modifier.weight(1f), Tinta.aviso, style = MaterialTheme.typography.bodyMedium)
        boton()
    }
}

private fun cantidad(modelo: Modelo): String? {
    if (modelo.seccion != Seccion.VIVO) return null
    val n = (modelo.listas[Tipo.VIVO] as? EstadoLista.Lista)?.elementos?.size ?: return null
    return NumberFormat.getIntegerInstance(Locale.US).format(n) + if (n == 1) " canal" else " canales"
}

/** Lo que va en la TV mientras se recorre el catálogo: tocarla vuelve al video. */
@Composable
private fun BarraTv(modelo: Modelo) {
    val r = modelo.reproduccion
    val actual = r.actual ?: return
    Column(Modifier.background(Tinta.superficie)) {
        HorizontalDivider(color = Tinta.lila.copy(.35f))
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = "Abrir el video", onClick = modelo::volverAlVideo)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(40.dp).background(Tinta.lila.copy(.17f), CircleShape), Alignment.Center) {
                Icono(Simbolo.Transmitir, Modifier.size(21.dp), Tinta.lila)
            }
            Column(Modifier.weight(1f)) {
                Text(actual.tituloCompleto, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text("Viendo en ${r.enTv}", color = Tinta.lila, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            IconButton(onClick = r::alternarPausa,
                modifier = Modifier.semantics { contentDescription = if (r.reproduciendo) "Pausar" else "Reanudar" }) {
                Icono(if (r.reproduciendo) Simbolo.Pausa else Simbolo.Play, Modifier.size(20.dp))
            }
            if (r.haySiguiente) IconButton(onClick = r::siguiente,
                modifier = Modifier.semantics { contentDescription = "Siguiente capítulo" }) {
                Icono(Simbolo.Siguiente, Modifier.size(19.dp))
            }
            IconButton(onClick = r::detener, modifier = Modifier.semantics { contentDescription = "Dejar de transmitir" }) {
                Icono(Simbolo.Cerrar, Modifier.size(19.dp), Tinta.suave)
            }
        }
    }
}

@Composable
internal fun BotonCuenta(alAbrir: () -> Unit) {
    IconButton(onClick = alAbrir, modifier = Modifier.semantics { contentDescription = "Tu cuenta" }) {
        Box(Modifier.size(38.dp).background(Tinta.superficie.copy(.76f), CircleShape)
            .border(1.dp, Tinta.papel.copy(.24f), CircleShape), Alignment.Center) {
            Icono(Simbolo.Cuenta, Modifier.size(22.dp))
        }
    }
}

@Composable
private fun Cabecera(seccion: Seccion, cantidad: String?, alAbrir: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val altoEscena = (maxWidth * .28f).coerceAtMost(252.dp)
        Noche(Modifier.matchParentSize(), cabecera = true)
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(start = 20.dp, end = 14.dp, top = 5.dp, bottom = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Marca() }
                if (seccion == Seccion.CINE) TransmitirSiDisponible()
                BotonCuenta(alAbrir)
            }
            if (seccion == Seccion.VIVO) {
                Spacer(Modifier.height(37.dp))
                Text(seccion.titulo, style = MaterialTheme.typography.headlineMedium, fontSize = 32.sp, lineHeight = 39.sp)
                Row(Modifier.heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    if (cantidad != null) {
                        Box(Modifier.size(7.dp).background(Tinta.aviso, CircleShape))
                        Text(cantidad, color = Tinta.suave, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            } else {
                val minimo = if (seccion == Seccion.CINE) 33.dp else 55.dp
                Spacer(Modifier.height(if (altoEscena > 150.dp) altoEscena - 61.dp else minimo))
            }
        }
    }
}

@Composable
internal fun TransmitirSiDisponible() {
    val contexto = LocalContext.current
    if (remember(contexto) { Transmision.disponible(contexto) }) {
        Box(Modifier.background(Tinta.fondo.copy(.68f), CircleShape)) {
            BotonTransmitir(conectado = Transmision.tv != null)
        }
    }
}

@Composable
private fun Navegacion(actual: Seccion, elegir: (Seccion) -> Unit) {
    Column(Modifier.background(Tinta.superficie).navigationBarsPadding()
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        HorizontalDivider(color = Tinta.filete.copy(.65f))
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val apaisado = maxWidth >= 600.dp
            Row(Modifier.widthIn(max = 840.dp).fillMaxWidth().selectableGroup()
                .height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                Seccion.entries.forEach { seccion ->
                    val activo = seccion == actual
                    val tono = if (activo) Tinta.lila else Tinta.suave
                    val peso = when (seccion) {
                        Seccion.INICIO -> .8f
                        Seccion.VIVO -> 1f
                        Seccion.CINE -> 1.38f
                    }
                    Box(Modifier.weight(peso).fillMaxHeight()
                        .selectable(activo, role = Role.Tab, onClick = { elegir(seccion) })
                        .heightIn(min = 52.dp).padding(vertical = 6.dp), Alignment.Center) {
                        val icono = @Composable {
                            Box(Modifier.size(48.dp, 29.dp)
                                .background(if (activo) Tinta.lila.copy(.18f) else androidx.compose.ui.graphics.Color.Transparent,
                                    CircleShape), Alignment.Center) {
                                Icono(seccion.icono, Modifier.size(22.dp), tono)
                            }
                        }
                        val nombre = @Composable {
                            Text(seccion.titulo, color = tono, style = MaterialTheme.typography.labelMedium,
                                fontSize = if (this@BoxWithConstraints.maxWidth < 360.dp) 12.sp else 13.sp, textAlign = TextAlign.Center,
                                fontWeight = if (activo) FontWeight.Bold else FontWeight.Medium)
                        }
                        if (apaisado) Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) { icono(); nombre() }
                        else Column(horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)) { icono(); nombre() }
                    }
                }
            }
        }
    }
}
