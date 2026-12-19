package tv.kumikitv.app

import tv.kumikitv.app.datos.EnlaceTele
import tv.kumikitv.app.datos.Credenciales
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasSetTextAction
import android.graphics.Bitmap
import androidx.lifecycle.ViewModelProvider
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import tv.kumikitv.app.BusquedaTele.Estado
import tv.kumikitv.app.ui.SinConexion
import tv.kumikitv.app.ui.LocalAnimar
import tv.kumikitv.app.ui.PasosTele
import org.robolectric.RuntimeEnvironment
import tv.kumikitv.app.ui.TemaKumiki
import tv.kumikitv.app.ui.Tinta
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
    @get:Rule(order = 0) val aplicacion = AplicacionPorPrueba()
    @get:Rule(order = 1) val app = createAndroidComposeRule<MainActivity>()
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

    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun `acceso desde la cuenta con letra grande`() {
        entrarCon(dias = 23)
        app.runOnIdle { RuntimeEnvironment.setFontScale(2f) }
        app.onNodeWithContentDescription("Tu cuenta").performClick()
        esperar("días restantes")
        app.onNodeWithText("Entrar en una tele").performScrollTo().assertIsDisplayed()
        captura("acceso/perfil-grande")
        app.onNodeWithText("Entrar en una tele").performClick()
        esperar("Buscando tu tele")
        captura("acceso/busqueda-grande")
    }

    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun `pasos en pantalla chica con espacio reservado para el teclado`() {
        var escala by mutableFloatStateOf(1f)
        var estado by mutableStateOf(Estado.BUSCANDO)
        var error by mutableStateOf<String?>(null)
        var pantallas by mutableIntStateOf(1)
        val escritos = mutableListOf<String>()
        app.runOnIdle {
            app.activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, escala),
                    LocalAnimar provides false) {
                    TemaKumiki {
                        Box(Modifier.fillMaxSize().padding(bottom = if (estado == Estado.CODIGO ||
                            estado == Estado.ENVIANDO) 300.dp else 0.dp), Alignment.BottomCenter) {
                            Surface(color = Tinta.superficie) {
                                PasosTele(estado, error, pantallas, escritos::add, { error = null },
                                    { error = null; estado = Estado.BUSCANDO }, {})
                            }
                        }
                    }
                }
            }
        }
        fun ver(paso: Estado, nombre: String) {
            estado = paso
            app.waitForIdle()
            app.mainClock.advanceTimeBy(300)
            captura("acceso/${escala}-$nombre")
        }
        for (tamano in listOf(1f, 2f)) {
            escala = tamano
            escritos.clear()
            pantallas = 1
            ver(Estado.BUSCANDO, "buscando")
            val titulo = app.onNodeWithText("Entrar en una tele")
            val inicio = titulo.getUnclippedBoundsInRoot().top
            ver(Estado.TARDA, "tarda")
            assertEquals(inicio, titulo.getUnclippedBoundsInRoot().top)
            app.onNodeWithText("Buscar otra vez").assertIsDisplayed()
            error = "La tele se desconectó. Vuelve a intentarlo."
            ver(Estado.TARDA, "desconexion")
            app.onNodeWithText("se desconectó", substring = true).assertIsDisplayed()
            app.onNodeWithText("Buscar otra vez").performScrollTo().performClick()
            esperar("Buscando tu tele")
            ver(Estado.CODIGO, "numeros")
            val campo = app.onNode(hasSetTextAction())
            val posicion = campo.getUnclippedBoundsInRoot()
            campo.assertIsDisplayed().assertIsFocused().performTextInput("07 85-2")
            assertTrue(escritos.isEmpty())
            ver(Estado.CODIGO, "parcial")
            campo.performTextInput("8")
            assertEquals(listOf("078528"), escritos)
            error = "Esos números no coinciden. Revisa los que salen en la tele."
            ver(Estado.CODIGO, "error")
            val aviso = app.onNodeWithText("no coinciden", substring = true).assertIsDisplayed()
            assertTrue("El teclado tapa el error", aviso.getUnclippedBoundsInRoot().bottom <= 340.dp)
            assertEquals(LiveRegionMode.Polite, aviso.fetchSemanticsNode().config[SemanticsProperties.LiveRegion])
            assertEquals(posicion, campo.getUnclippedBoundsInRoot())
            campo.assertIsFocused().performTextInput("078529")
            assertEquals(listOf("078528", "078529"), escritos)
            ver(Estado.ENVIANDO, "enviando")
            app.onNode(hasSetTextAction()).assertDoesNotExist()
            assertEquals(posicion, app.onNodeWithContentDescription("Números de la tele").getUnclippedBoundsInRoot())
            ver(Estado.LISTO, "una-pantalla")
            app.onNodeWithText("una pantalla", substring = true).assertExists()
            pantallas = 2
            ver(Estado.LISTO, "listo")
            app.onNodeWithText("una pantalla", substring = true).assertDoesNotExist()
        }
    }

    @Test fun `actualizaciones en inicio y perfil`() = actualizaciones(1f)

    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun `actualizaciones con letra grande`() = actualizaciones(2f)

    private fun actualizaciones(escala: Float) {
        entrarCon(23)
        val modelo = ViewModelProvider(app.activity)[Modelo::class.java]
        fun ver(nombre: String) {
            app.mainClock.advanceTimeBy(600)
            captura("version/$escala-$nombre")
        }
        fun mostrar(texto: String) = app.onNodeWithText(texto, substring = true).performScrollTo().assertIsDisplayed()
        fun anunciar(texto: String) {
            esperar(texto)
            assertEquals(LiveRegionMode.Polite, mostrar(texto).fetchSemanticsNode().config[SemanticsProperties.LiveRegion])
        }
        VersionFalsa(modelo, 990 + escala.toInt()).use { version ->
            app.runOnIdle {
                modelo.cerrarAviso()
                RuntimeEnvironment.setFontScale(escala)
                modelo.actualizador.revisar()
            }
            esperar("Ahora no")
            ver("pendiente")
            version.falla = true
            app.onNodeWithText("Actualizar").performScrollTo().performClick()
            app.waitForIdle()
            assertEquals(Actualizador.Estado.DESCARGANDO, modelo.actualizador.estado)
            esperar("Descargando")
            app.waitUntil(8_000) { app.waitForIdle(); modelo.actualizador.avance == .5f }
            anunciar("Descargando")
            ver("descarga")
            version.continuar()
            anunciar("No se pudo actualizar")
            ver("fallo")
            mostrar("Ahora no").performClick()
            app.waitUntilDoesNotExist(hasText("Ahora no"), 5_000)
            ver("pospuesta")
            app.onNodeWithContentDescription("Tu cuenta").performClick()
            esperar("Actualizar catálogo")
            mostrar("Actualizar catálogo")
            ver("catalogo")
            val responder = servidor.responder
            val espera = CountDownLatch(1)
            servidor.responder = {
                if ("get_live_streams" in it) { espera.await(12, TimeUnit.SECONDS); 500 to "" }
                else responder(it)
            }
            mostrar("Actualizar catálogo").performClick()
            anunciar("Puedes seguir viendo")
            ver("en-curso")
            espera.countDown()
            anunciar("No se actualizó todo")
            ver("incompleto")
            servidor.responder = responder
            mostrar("Actualizar catálogo").performClick()
            anunciar("Listo.")
            ver("listo")
            version.falla = false
            app.onNodeWithText("Actualizar").performScrollTo().assertIsDisplayed()
            ver("reintento")
            app.onNodeWithText("Actualizar").performScrollTo().performClick()
            anunciar("Lista para instalar")
            version.comprobarInstalador()
            mostrar("El audio")
            ver("instalar")
            mostrar("Cerrar sesión").performClick()
            mostrar("Cancelar").performClick()
            app.onNodeWithContentDescription("Cerrar perfil").performScrollTo().performClick()
            app.waitUntilDoesNotExist(hasText("Cerrar sesión"), 5_000)
            assertEquals(null, modelo.renovacion)
            app.onNodeWithText("Ahora no").assertDoesNotExist()
        }
    }

    @Test @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun `actualizaciones al entrar y sin conexion`() {
        val modelo = ViewModelProvider(app.activity)[Modelo::class.java]
        VersionFalsa(modelo, 998).use { version ->
            esperar("Entra a kumikiTV")
            app.runOnIdle { modelo.actualizador.revisar() }
            esperar("Instalar versión nueva")
            val instalar = app.onNodeWithText("Instalar versión nueva de kumikiTV")
            instalar.performScrollTo().assertIsDisplayed()
            captura("version/entrar")
            app.runOnIdle {
                app.activity.setContent {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                        TemaKumiki { Surface { SinConexion(Pantalla.SinConexion("No se pudo contactar con el servidor. Revisa tu internet y la dirección."), modelo) } }
                    }
                }
            }
            esperar("Entrar con otra cuenta")
            instalar.performScrollTo().assertIsDisplayed()
            captura("version/sin-conexion")
            version.continuar()
            instalar.performClick()
            esperar("Lista para instalar")
            version.comprobarInstalador()
        }
    }

    @Test fun `actualizaciones por wifi desde el aviso de inicio`() {
        entrarCon(23)
        val modelo = ViewModelProvider(app.activity)[Modelo::class.java]
        VersionFalsa(modelo, 997, wifi = true).use { version ->
            app.runOnIdle { modelo.cerrarAviso(); modelo.actualizador.revisar() }
            esperar("Descargando")
            app.waitUntil(8_000) { app.waitForIdle(); modelo.actualizador.avance == .5f }
            esperar("Ahora no")
            app.mainClock.advanceTimeBy(500)
            captura("version/wifi")
            version.continuar()
            esperar("Lista para instalar")
            captura("version/lista")
            app.onNodeWithText("Actualizar").performClick()
            app.waitForIdle()
            version.comprobarInstalador()
        }
    }
}
