package tv.kumikitv.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
        val compacto = maxHeight < 540.dp || WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
        Column(Modifier.fillMaxSize()) {
            AnimatedVisibility(!compacto, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                CompositionLocalProvider(LocalAnimar provides (LocalAnimar.current && !desplazando)) {
                    Cabecera(seccion, cantidad(modelo)) { cuenta = true }
                }
            }
            if (compacto) Spacer(Modifier.statusBarsPadding())
            Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                modelo.aviso?.let { aviso ->
                    Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(aviso, Modifier.weight(1f), Tinta.aviso, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = modelo::cerrarAviso) { Text("Entendido") }
                    }
                }
                posiciones.SaveableStateProvider(seccion.name) {
                    when (seccion) {
                        Seccion.INICIO -> Inicio(modelo)
                        Seccion.VIVO -> Catalogo(modelo, Tipo.VIVO, compacto, { desplazando = it }) { cuenta = true }
                        Seccion.CINE -> Cine(modelo, compacto, { desplazando = it }) { cuenta = true }
                    }
                }
            }
            val r = modelo.reproduccion
            AnimatedVisibility(r.enTv != null && modelo.viendo == null && r.actual != null,
                enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                BarraTv(modelo)
            }
            Navegacion(seccion) {
                foco.clearFocus()
                if (it != seccion) modelo.irA(it)
            }
        }
    }
    if (cuenta) Perfil(modelo) { cuenta = false }
}

private fun cantidad(modelo: Modelo): String? {
    val (tipo, uno, varios) = when (modelo.seccion) {
        Seccion.INICIO -> return null
        Seccion.VIVO -> Triple(Tipo.VIVO, "canal", "canales")
        Seccion.CINE -> if (modelo.cine == Tipo.SERIE) Triple(Tipo.SERIE, "serie", "series")
        else Triple(Tipo.PELICULA, "película", "películas")
    }
    val n = (modelo.listas[tipo] as? EstadoLista.Lista)?.elementos?.size ?: return null
    return NumberFormat.getIntegerInstance(Locale.US).format(n) + " " + if (n == 1) uno else varios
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
    Box(Modifier.fillMaxWidth()) {
        Noche(Modifier.matchParentSize(), cabecera = true)
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(start = 20.dp, end = 14.dp, top = 5.dp, bottom = 8.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Marca()
                BotonCuenta(alAbrir)
            }
            Spacer(Modifier.height(37.dp))
            AnimatedContent(seccion, transitionSpec = {
                (fadeIn(tween(250, 80)) + slideInVertically { it / 4 }).togetherWith(fadeOut(tween(140)))
            }, label = "Título") {
                Text(it.titulo, style = MaterialTheme.typography.headlineMedium, fontSize = 32.sp, lineHeight = 39.sp)
            }
            Row(Modifier.heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                if (cantidad != null) {
                    if (seccion == Seccion.VIVO) Box(Modifier.size(7.dp).background(Tinta.aviso, CircleShape))
                    Text(cantidad, color = Tinta.suave, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun Navegacion(actual: Seccion, elegir: (Seccion) -> Unit) {
    Column(Modifier.background(Tinta.superficie).navigationBarsPadding()) {
        HorizontalDivider(color = Tinta.filete.copy(.65f))
        Row(Modifier.selectableGroup().fillMaxWidth().padding(horizontal = 8.dp)) {
            Seccion.entries.forEach { seccion ->
                val activo = seccion == actual
                val tono by animateColorAsState(if (activo) Tinta.lila else Tinta.suave, label = "Pestaña")
                Column(Modifier.weight(1f).clip(MaterialTheme.shapes.medium)
                    .selectable(activo, role = Role.Tab, onClick = { elegir(seccion) })
                    .padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(58.dp, 32.dp), Alignment.Center) {
                        androidx.compose.animation.AnimatedVisibility(
                            activo, enter = expandHorizontally(expandFrom = Alignment.CenterHorizontally) + fadeIn(),
                            exit = shrinkHorizontally(shrinkTowards = Alignment.CenterHorizontally) + fadeOut(),
                        ) { Box(Modifier.size(58.dp, 32.dp).background(Tinta.lila.copy(.17f), CircleShape)) }
                        Icono(seccion.icono, Modifier.size(23.dp), tono)
                    }
                    Text(seccion.titulo, color = tono, style = MaterialTheme.typography.labelMedium,
                        fontSize = 13.sp, fontWeight = if (activo) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}
