package tv.kumikitv.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.kumikitv.app.R

/** Paleta de la escena nocturna de kumikiTV web. */
object Tinta {
    val fondo = Color(0xFF0A0C20)
    val superficie = Color(0xFF14172F)
    val realce = Color(0xFF1F2344)
    val filete = Color(0xFF343960)
    val papel = Color(0xFFF6F3EF)
    val suave = Color(0xFFB9BAD0)
    val lila = Color(0xFFC0ADFF)
    val aviso = Color(0xFFFFB469)
    val error = Color(0xFFFF9D94)
}

@OptIn(ExperimentalTextApi::class)
private fun geist(peso: FontWeight) = Font(
    R.font.geist, weight = peso,
    variationSettings = FontVariation.Settings(FontVariation.weight(peso.weight)),
)

val Geist = FontFamily(
    geist(FontWeight.Normal), geist(FontWeight.Medium), geist(FontWeight.SemiBold), geist(FontWeight.Bold),
)
val GeistMono = FontFamily(Font(R.font.geist_mono))

private val colores = darkColorScheme(
    primary = Tinta.lila, onPrimary = Tinta.fondo,
    secondaryContainer = Tinta.realce, onSecondaryContainer = Tinta.lila,
    background = Tinta.fondo, onBackground = Tinta.papel,
    surface = Tinta.fondo, onSurface = Tinta.papel,
    surfaceContainer = Tinta.superficie, surfaceContainerHigh = Tinta.realce,
    surfaceVariant = Tinta.realce, onSurfaceVariant = Tinta.suave,
    outline = Color(0xFF62689A), outlineVariant = Tinta.filete, error = Tinta.error,
)

private val letras = Typography().run {
    copy(
        headlineMedium = headlineMedium.copy(fontFamily = Geist, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp),
        titleLarge = titleLarge.copy(fontFamily = Geist, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp),
        titleMedium = titleMedium.copy(fontFamily = Geist, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.25).sp),
        bodyLarge = bodyLarge.copy(fontFamily = Geist),
        bodyMedium = bodyMedium.copy(fontFamily = Geist),
        bodySmall = bodySmall.copy(fontFamily = Geist),
        labelLarge = labelLarge.copy(fontFamily = Geist, fontWeight = FontWeight.SemiBold),
        labelMedium = labelMedium.copy(fontFamily = Geist, fontWeight = FontWeight.SemiBold),
    )
}

@Composable
fun TemaKumiki(contenido: @Composable () -> Unit) = MaterialTheme(
    colorScheme = colores, typography = letras,
    shapes = Shapes(small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp)),
    content = contenido,
)
