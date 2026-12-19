package tv.kumikitv.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser

// Trazos de la web sobre la misma cuadrícula de 24 unidades.
internal enum class Simbolo(trazo: String) {
    Mas("M5 12h.01M12 12h.01M19 12h.01"),
    Estrella("M12 1.5l3.3 6.7 7.4 1.1-5.4 5.2 1.3 7.4-6.6-3.5-6.6 3.5 1.3-7.4-5.4-5.2 7.4-1.1Z"),
    Reiniciar("M3 4v6h6M3 10a9 9 0 1 1 .6 6"),
    Info("M22 12a10 10 0 1 1-20 0a10 10 0 1 1 20 0M12 11v6M12 7v.2"),
    Adelante("M9 5l7 7-7 7"),
    Listo("M4 12l5 5L20 6"),
    Casa("M3 11.5 12 4l9 7.5M5.5 9.5V19q0 1 1 1h11q1 0 1-1V9.5M10 20v-5.5h4V20"),
    Wifi("M2 8Q12 0 22 8M5.5 12Q12 6.5 18.5 12M9 16Q12 13.5 15 16M12 20h.01"),
    Tv("M3 6h18q1 0 1 1v11q0 1-1 1H3q-1 0-1-1V7q0-1 1-1ZM8 2l4 4 4-4M8 22h8"),
    Cine("M3 9h18v10q0 2-2 2H5q-2 0-2-2ZM3 9l-1-4 18-3 1 4ZM7 4l3 4m4-5 3 4"),
    Series("M4 9H20Q22 9 22 11V19Q22 21 20 21H4Q2 21 2 19V11Q2 9 4 9ZM5 6H19M8 3H16M10.5 12.5L14.5 15L10.5 17.5Z"),
    Filtro("M3 5h18M6 12h12M9 19h6"),
    Desplegar("M6 9l6 6 6-6"),
    Buscar("M17 10.5a6.5 6.5 0 1 1-13 0a6.5 6.5 0 1 1 13 0M15.5 15.5 21 21"),
    Cuenta("M16 8a4 4 0 1 1-8 0a4 4 0 1 1 8 0M4 21Q4 15 12 15Q20 15 20 21"),
    Play("M6 4Q6 2 8 3l13 8q1.5 1 0 2L8 21q-2 1-2-1Z"),
    Cerrar("M5 5l14 14M5 19 19 5"),
    Volver("M20 12H4M11 5l-7 7 7 7"),
    Pausa("M8 5v14M16 5v14"),
    Siguiente("M6 5.5Q6 4.5 7 5l9 6.2q1 .8 0 1.6L7 19q-1 .5-1-.5ZM19 5v14"),
    Transmitir("M2 8V6Q2 4 4 4H20Q22 4 22 6V18Q22 20 20 20H14M2 12A9 9 0 0 1 11 21M2 16A5 5 0 0 1 7 21M2.5 20.5h.01"),
    Enlace("M10 13a5 5 0 0 0 7.6.5l3-3a5 5 0 0 0-7.1-7l-1.8 1.8M14 11a5 5 0 0 0-7.6-.5l-3 3a5 5 0 0 0 7.1 7l1.8-1.8"),
    Clave("M5 10H19Q20 10 20 11V20Q20 21 19 21H5Q4 21 4 20V11Q4 10 5 10ZM7 10V8A5 5 0 1 1 17 8V10M12 14V17");

    val path = PathParser().parsePathString(trazo).toPath()
}

@Composable
internal fun Icono(simbolo: Simbolo, modifier: Modifier, color: Color = LocalContentColor.current) {
    Canvas(modifier) {
        withTransform({ scale(size.width / 24, size.height / 24, androidx.compose.ui.geometry.Offset.Zero) }) {
            drawPath(simbolo.path, color, style = if (simbolo == Simbolo.Play || simbolo == Simbolo.Estrella) Fill else
                Stroke(width = if (simbolo == Simbolo.Mas) 3.5f else 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
