package tv.kumikitv.app

import tv.kumikitv.app.datos.EnlaceTele
import tv.kumikitv.app.datos.Credenciales
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasSetTextAction
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w392dp-h850dp-port-xhdpi")
class PerfilTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val servidor = ServidorFalso()

    @After fun cerrar() = servidor.close()

    private fun esperar(texto: String) = app.waitUntilAtLeastOneExists(hasText(texto, substring = true), 15_000)

    private fun captura(nombre: String) {
        app.waitForIdle()
        val archivo = File("build/capturas/$nombre.png").apply { parentFile!!.mkdirs() }
        archivo.outputStream().use {
            app.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun entrarCon(dias: Int) {
        // Al mediodía del día de vencimiento: así la cuenta da los mismos días a cualquier hora de la prueba.
        val vence = java.util.Calendar.getInstance().run {
            set(java.util.Calendar.HOUR_OF_DAY, 12); set(java.util.Calendar.MINUTE, 0)
            add(java.util.Calendar.DAY_OF_MONTH, dias)
            timeInMillis / 1000
        }
        servidor.responder = { ruta ->
            200 to when {
                "get_live_streams" in ruta -> """[{"num":1,"name":"Canal Uno","stream_id":1}]"""
                "action=" in ruta -> "[]"
                else -> """{"user_info":{"username":"ana","auth":1,"status":"Active","exp_date":"$vence",
                    "is_trial":"0","active_cons":"1","max_connections":"2","created_at":"1700000000"}}"""
            }
        }
        esperar("Entra a kumikiTV")
        app.onNodeWithText("Servidor o enlace").performTextInput(servidor.url)
        app.onNodeWithText("Usuario").performTextInput("ana")
        app.onNodeWithText("Contraseña").performTextInput("secreta")
        app.onNodeWithText("Entrar de todos modos").performScrollTo().performClick()
        esperar("Ver TV en vivo")
    }

    @Test fun `el perfil muestra los dias, el servicio y la version`() {
        entrarCon(dias = 23)
        app.waitUntilAtLeastOneExists(hasContentDescription("Tu cuenta"), 5_000)
        app.onNodeWithContentDescription("Tu cuenta").performClick()
        esperar("días restantes")
        app.onNodeWithText("23").assertExists()
        app.onNodeWithText("1 de 2 en uso").assertExists()
        app.onNodeWithText("Pantallas al mismo tiempo").assertExists()
        app.onNodeWithText("Versión").assertExists()
        app.waitUntilDoesNotExist(hasText("Actualizando…"), 10_000)
        captura("7-perfil")
        app.onNodeWithText("Cerrar sesión").performScrollTo().performClick()
        esperar("tendrás que volver a ingresar")
        app.onNodeWithText("Cancelar").performClick()
        app.onNodeWithText("Cerrar sesión").performScrollTo().performClick()
        app.onNodeWithText("Cerrar sesión").performScrollTo().performClick()
        esperar("Entra a kumikiTV")
    }

    @Test fun `avisa cuando la cuenta esta por vencer`() {
        entrarCon(dias = 3)
        esperar("Tu cuenta vence en 3 días")
        captura("8-aviso-vence")
    }

    @Test fun `pasa la cuenta a una tele con los numeros que muestra`() {
        val cerca = CercaniaFalsa()
        Cercania.crear = { cerca }
        val codigos = java.util.concurrent.LinkedBlockingQueue<String>()
        val recibidas = java.util.concurrent.LinkedBlockingQueue<Credenciales>()
        EnlaceTele({ if (it != null) codigos.put(it) }, recibidas::put).use { tele ->
            entrarCon(dias = 23)
            app.onNodeWithContentDescription("Tu cuenta").performClick()
            esperar("días restantes")
            app.onNodeWithText("Entrar en una tele").performScrollTo().performClick()
            esperar("Buscando tu tele")
            captura("8-tele-buscando")
            cerca.aparece(tele.puerto)
            app.waitUntilAtLeastOneExists(hasSetTextAction(), 10_000)
            val codigo = codigos.poll(5, java.util.concurrent.TimeUnit.SECONDS)!!
            app.onNode(hasSetTextAction()).performTextInput(if (codigo == "111111") "222222" else "111111")
            esperar("no coinciden")
            captura("8-tele-error")
            assertTrue(recibidas.isEmpty())
            app.onNode(hasSetTextAction()).performTextReplacement(codigo)
            esperar("Tu tele está entrando")
            captura("8-tele-listo")
            assertEquals("secreta", recibidas.poll(5, java.util.concurrent.TimeUnit.SECONDS)!!.clave)
        }
        assertFalse("Al terminar deja de buscar", cerca.buscando)
    }
}
