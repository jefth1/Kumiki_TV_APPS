package tv.kumikitv.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import tv.kumikitv.app.ui.App
import tv.kumikitv.app.ui.TemaKumiki
import tv.kumikitv.app.ui.Transmision

class MainActivity : ComponentActivity() {
    private val modelo: Modelo by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val barras = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(barras, barras)
        setContent { TemaKumiki { App(modelo) } }
    }

    override fun onStart() {
        super.onStart()
        Transmision.buscar(this, true)
        modelo.reproduccion.reconectar()
        modelo.actualizador.revisar()
    }

    override fun onStop() {
        Transmision.buscar(this, false)
        super.onStop()
    }
}
