package tv.kumikitv.app.ui.tele

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.kumikitv.app.ui.GeistMono
import tv.kumikitv.app.ui.Icono
import tv.kumikitv.app.ui.LocalAnimar
import tv.kumikitv.app.ui.Noche
import tv.kumikitv.app.ui.Simbolo
import tv.kumikitv.app.ui.Tinta

/** Margen que algunas teles recortan en las orillas. */
internal val MARGEN = 48.dp
internal val MARGEN_ALTO = 27.dp

/** Lo último que tuvo el foco en una [Capa], para regresar ahí cuando se cierra lo que tenía encima. */
private class Memoria { var ultimo: FocusRequester? = null; var anota = true }
private val LocalMemoria = staticCompositionLocalOf { Memoria() }

/**
 * Todo lo que se puede elegir con el control. Con el foco crece y se marca: en la tele no hay dedo ni puntero.
 * [nombre] es para el lector de pantalla cuando el contenido no lleva texto, como una carátula.
 */
@Composable
internal fun Enfocable(
    alPulsar: (() -> Unit)?, modifier: Modifier = Modifier, forma: Shape = MaterialTheme.shapes.small,
    escala: Float = 1.035f, nombre: String? = null,
    fuente: MutableInteractionSource = remember { MutableInteractionSource() },
    contenido: @Composable BoxScope.(Boolean) -> Unit,
) {
    // Al volver, Android puede dar el foco antes de que se empiecen a recibir las interacciones.
    var foco by remember { mutableStateOf(false) }
    val tamano by animateFloatAsState(if (foco) 1f else 1f / escala,
        tween(105), label = "Foco")
    val memoria = LocalMemoria.current
    val propio = remember { FocusRequester() }
    // El tamaño máximo es el medido. Incluso en el extremo de una lista cabe todo el contorno.
    Box(modifier.graphicsLayer { scaleX = tamano; scaleY = tamano }.clip(forma)
        .then(if (foco) Modifier.border(4.dp, Tinta.papel, forma) else Modifier)
        .then(if (nombre == null) Modifier else Modifier.semantics { contentDescription = nombre })
        .focusRequester(propio).onFocusChanged {
            foco = it.hasFocus
            if (it.isFocused && memoria.anota) memoria.ultimo = propio
        }
        .then(if (alPulsar != null) Modifier.clickable(fuente, indication = null, onClick = alPulsar) else Modifier), propagateMinConstraints = true) { contenido(foco) }
}

@Composable
internal fun BotonTele(
    texto: String, simbolo: Simbolo?, modifier: Modifier = Modifier, activo: Boolean = false,
    plano: Boolean = false, alPulsar: () -> Unit,
) {
    Enfocable(alPulsar, modifier.semantics { selected = activo }, MaterialTheme.shapes.medium) { foco ->
        val tinta = if (foco) Tinta.fondo else if (activo) Tinta.lila else Tinta.papel
        val fondo = when {
            foco -> Tinta.papel
            activo -> Tinta.lila.copy(.17f)
            plano -> Color.Transparent
            else -> Tinta.realce
        }
        Row(Modifier.background(fondo).heightIn(min = 44.dp).padding(horizontal = 13.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (simbolo != null) Icono(simbolo, Modifier.size(20.dp), tinta)
            Text(texto, color = tinta, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun Paisaje(modifier: Modifier) {
    CompositionLocalProvider(LocalAnimar provides false) { Noche(modifier, cabecera = true) }
}

@Composable
internal fun Rotulo(texto: String) {
    Text(texto, color = Tinta.lila, fontSize = 14.sp, letterSpacing = 1.sp, fontFamily = GeistMono)
}

/**
 * Una pantalla encima de otra. Las de abajo siguen vivas, pero el control no debe llegar a ellas;
 * al volver, el foco regresa a donde estaba.
 */
@Composable
internal fun Capa(alFrente: Boolean, contenido: @Composable () -> Unit) {
    val memoria = remember { Memoria() }
    val frente by rememberUpdatedState(alFrente)
    // Al quitarse la de encima, Android le da el foco a lo primero que encuentra: eso no se anota.
    if (!alFrente) memoria.anota = false
    CompositionLocalProvider(LocalMemoria provides memoria) {
        Box(Modifier.fillMaxSize().focusProperties { onEnter = { if (!frente) cancelFocusChange() } }.focusGroup()) { contenido() }
    }
    LaunchedEffect(alFrente) {
        if (alFrente && !memoria.anota) {
            withFrameNanos { }
            memoria.ultimo?.enfocar()
            memoria.anota = true
        }
    }
}

/** Pedir el foco de algo que aún no está en pantalla lanza un error: aquí solo se ignora. */
internal fun FocusRequester.enfocar() {
    try { requestFocus() } catch (_: IllegalStateException) { }
}
