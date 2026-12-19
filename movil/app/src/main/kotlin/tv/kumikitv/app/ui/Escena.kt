package tv.kumikitv.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.withFrameMillis
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.kumikitv.app.R

@Composable
internal fun Marca(grande: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Image(painterResource(R.drawable.marca), null, Modifier.size(if (grande) 48.dp else 32.dp))
        Text("kumikiTV", color = Tinta.papel, fontFamily = Geist, fontWeight = FontWeight.Bold,
            letterSpacing = (-1).sp, fontSize = if (grande) 36.sp else 23.sp)
    }
}

/** Falso mientras hay video o se desliza una lista: la escena se queda quieta y no gasta cuadros. */
internal val LocalAnimar = compositionLocalOf { true }

/**
 * Reloj de la escena: unos 30 cuadros por segundo bastan para unas colas que se mecen despacio,
 * y deja libre la pantalla de 120 Hz para la lista. Al pausarse conserva el punto donde iba.
 */
@Composable
private fun relojEscena(animar: Boolean): State<Long> = produceState(0L, animar) {
    if (!animar) return@produceState
    val base = value
    val inicio = withFrameMillis { it }
    while (true) {
        withFrameMillis { value = base + it - inicio }
        delay(33)
    }
}

/** Los mismos fotogramas clave de antes (tiempos iguales, curva FastOutSlowIn por tramo). */
private fun balanceo(tiempo: Long, duracion: Int, angulos: FloatArray): Float {
    val tramos = angulos.size - 1
    val pos = (tiempo % duracion).toFloat() / duracion * tramos
    val i = pos.toInt().coerceAtMost(tramos - 1)
    val avance = FastOutSlowInEasing.transform(pos - i)
    return angulos[i] + (angulos[i + 1] - angulos[i]) * avance
}

private val colaGris = floatArrayOf(0f, 0f, 5f, -2f, 3f, 0f, 0f)
private val colaNaranja = floatArrayOf(0f, -4f, 2f, -3f, 0f, 0f, 0f)
private val colaCrema = floatArrayOf(0f, 0f, 0f, 3.5f, -2.5f, 1.5f, 0f)

/** Coordenadas del lienzo original de la web (1672 × 941). Cada cola gira desde su raíz. */
@Composable
internal fun Noche(modifier: Modifier, cabecera: Boolean = false) {
    val paisaje = ImageBitmap.imageResource(R.drawable.noche)
    val haku = ImageBitmap.imageResource(R.drawable.cola_haku)
    val kumi = ImageBitmap.imageResource(R.drawable.cola_kumi)
    val suki = ImageBitmap.imageResource(R.drawable.cola_suki)
    val reloj = relojEscena(LocalAnimar.current)
    Canvas(modifier.clipToBounds()) {
        val t = reloj.value
        val gris = balanceo(t, 7200, colaGris)
        val naranja = balanceo(t, 9400, colaNaranja)
        val crema = balanceo(t, 11800, colaCrema)
        val escala = maxOf(size.width / paisaje.width, size.height / paisaje.height)
        val x = (size.width - paisaje.width * escala) * if (cabecera) .84f else .96f
        val y = (size.height - paisaje.height * escala) * .66f
        withTransform({
            translate(x, y)
            scale(escala, escala, Offset.Zero)
        }) {
            drawImage(paisaje)
            rotate(gris, Offset(1178f, 703f)) { drawImage(haku, Offset(1129f, 702f)) }
            rotate(naranja, Offset(1325f, 693f)) { drawImage(kumi, Offset(1270f, 692f)) }
            rotate(crema, Offset(1455f, 688f)) { drawImage(suki, Offset(1397f, 687f)) }
        }
        val noche = Tinta.fondo
        drawRect(Brush.verticalGradient(
            0f to noche.copy(.72f), .36f to Color.Transparent,
            .68f to Color.Transparent, 1f to noche,
        ))
        if (cabecera) drawRect(Brush.horizontalGradient(
            0f to noche.copy(.94f), .32f to noche.copy(.72f), .67f to Color.Transparent,
        ))
    }
}

@Composable
internal fun Bienvenida(progreso: Animatable<Float, AnimationVector1D>) {
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
        val alto = minOf(maxHeight, maxWidth * 1.22f)
        Box(Modifier.fillMaxWidth().height(alto).graphicsLayer {
            scaleX = 1.09f - progreso.value * .09f
            scaleY = scaleX
            alpha = progreso.value
        }) {
            Noche(Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()) {
                drawRect(Brush.verticalGradient(listOf(Tinta.fondo, Color.Transparent), endY = size.height * .55f))
            }
        }
        Box(Modifier.offset(y = -alto * .18f).graphicsLayer {
            alpha = ((progreso.value - .12f) * 1.5f).coerceIn(0f, 1f)
            translationY = 28.dp.toPx() * (1 - progreso.value)
        }) { Marca(grande = true) }
    }
}
