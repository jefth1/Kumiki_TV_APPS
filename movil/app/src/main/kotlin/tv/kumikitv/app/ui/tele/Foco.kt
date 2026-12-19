package tv.kumikitv.app.ui.tele

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import tv.kumikitv.app.ui.Icono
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
    alPulsar: () -> Unit, modifier: Modifier = Modifier, forma: Shape = MaterialTheme.shapes.small,
    escala: Float = 1.06f, nombre: String? = null, contenido: @Composable BoxScope.(Boolean) -> Unit,
) {
    val fuente = remember { MutableInteractionSource() }
    val foco by fuente.collectIsFocusedAsState()
    val tamano by animateFloatAsState(if (foco) escala else 1f, tween(120), label = "Foco")
    val memoria = LocalMemoria.current
    val propio = remember { FocusRequester() }
    Box(modifier.graphicsLayer { scaleX = tamano; scaleY = tamano }.clip(forma)
        .border(3.dp, if (foco) Tinta.papel else Color.Transparent, forma)
        .then(if (nombre == null) Modifier else Modifier.semantics { contentDescription = nombre })
        .focusRequester(propio).onFocusChanged { if (it.isFocused && memoria.anota) memoria.ultimo = propio }
        .clickable(fuente, indication = null, onClick = alPulsar), propagateMinConstraints = true) { contenido(foco) }
}

@Composable
internal fun BotonTele(texto: String, simbolo: Simbolo?, modifier: Modifier = Modifier, activo: Boolean = false, alPulsar: () -> Unit) {
    Enfocable(alPulsar, modifier, MaterialTheme.shapes.medium) { foco ->
        val tinta = if (foco || activo) Tinta.fondo else Tinta.papel
        Row(Modifier.background(if (foco) Tinta.papel else if (activo) Tinta.lila else Tinta.realce)
            .heightIn(min = 44.dp).padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            if (simbolo != null) Icono(simbolo, Modifier.size(18.dp), tinta)
            Text(texto, color = tinta, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
    }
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
