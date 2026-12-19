package tv.kumikitv.app

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.imageDecoderEnabled
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.kumikitv.app.datos.ArchivoHistorial
import tv.kumikitv.app.datos.Credenciales
import java.io.File

/** Deja en build/capturas/muestra cada pantalla de la app con contenido, para revisar el diseño. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w392dp-h850dp-port-xhdpi")
class MuestraTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val servidor = ServidorFalso()
    private val muestra = Muestra(servidor)

    @Before fun entrar() {
        // El decodificador nuevo de Android tira el proceso de pruebas (falla de Robolectric); el clásico no.
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(app.activity).imageDecoderEnabled(false).build())
        esperar("Entra a kumikiTV")
        // La carpeta que ve el modelo: entre pruebas, Android recuerda la aplicación de la anterior.
        val carpeta = ViewModelProvider(app.activity)[Modelo::class.java].getApplication<Application>().noBackupFilesDir
        ArchivoHistorial(carpeta, Credenciales.desde(servidor.url, "ana", "secreta")).guardar(muestra.historial())
        app.onNodeWithText("Servidor o enlace").performTextInput(servidor.url)
        app.onNodeWithText("Usuario").performTextInput("ana")
        app.onNodeWithText("Contraseña").performTextInput("secreta")
        app.onNodeWithText("Entrar de todos modos").performScrollTo().performClick()
        esperar("Seguir viendo")
        app.onNodeWithText("Entendido").performClick()
    }

    @After fun cerrar() = servidor.close()

    private fun esperar(texto: String) = try {
        app.waitUntilAtLeastOneExists(hasText(texto, substring = true), 15_000)
    } catch (e: Throwable) {
        val visibles = app.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes()
            .flatMap { it.config[SemanticsProperties.Text] }
        throw AssertionError("No apareció «$texto». A la vista: $visibles. Pedidos: ${servidor.pedidos.takeLast(8)}", e)
    }

    private fun seccion(nombre: String) =
        app.onNode(hasText(nombre) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()

    private fun captura(nombre: String) {
        // Las carátulas llegan por la red del servidor falso: se les da un momento.
        repeat(12) { app.waitForIdle(); Thread.sleep(60); app.mainClock.advanceTimeBy(60) }
        val archivo = File("build/capturas/muestra/$nombre.png").apply { parentFile!!.mkdirs() }
        archivo.outputStream().use {
            app.onAllNodes(isRoot()).onLast().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun `inicio y tv en vivo`() {
        captura("01-inicio")
        seccion("TV en vivo")
        esperar("Noticias 24")
        captura("02-tv-en-vivo")
    }

    @Test fun `peliculas, series y busqueda`() {
        seccion("Películas y series")
        esperar("Niebla")
        captura("03-peliculas")
        app.onNodeWithText("Series").performClick()
        esperar("Barrio Norte")
        captura("04-series")
    }

    @Test fun `fichas de pelicula`() {
        seccion("Películas y series")
        esperar("Los gatos del puerto")
        app.onAllNodes(hasText("El faro de noviembre")).onFirst().performClick()
        esperar("último farero")
        captura("05-ficha-pelicula-a-medias")
        app.onNodeWithText("Volver").performClick()
        app.onAllNodes(hasText("Niebla")).onFirst().performClick()
        esperar("Buscar tráiler")
        captura("06-ficha-sin-datos")
    }

    @Test fun `ficha de serie`() {
        seccion("Películas y series")
        app.onNodeWithText("Series").performClick()
        esperar("Barrio Norte")
        app.onAllNodes(hasText("Guardianes de la costa")).onFirst().performClick()
        esperar("Viento del este")
        captura("07-ficha-serie")
        app.onNodeWithText("Viento del este").performScrollTo()
        captura("08-ficha-serie-capitulos")
    }
}
