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
import androidx.compose.ui.test.hasContentDescription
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
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollToNode
import tv.kumikitv.app.ui.*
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

    private val modelo get() = ViewModelProvider(app.activity)[Modelo::class.java]

    private fun entrar(nueva: Boolean = false) {
        // El decodificador nuevo de Android tira el proceso de pruebas (falla de Robolectric); el clásico no.
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(app.activity).imageDecoderEnabled(false).build())
        esperar("Entra a kumikiTV")
        // La carpeta que ve el modelo: entre pruebas, Android recuerda la aplicación de la anterior.
        val carpeta = ViewModelProvider(app.activity)[Modelo::class.java].getApplication<Application>().noBackupFilesDir
        if (!nueva) ArchivoHistorial(carpeta, Credenciales.desde(servidor.url, "ana", "secreta")).guardar(muestra.historial())
        app.onNodeWithText("Servidor o enlace").performTextInput(servidor.url)
        app.onNodeWithText("Usuario").performTextInput("ana")
        app.onNodeWithText("Contraseña").performTextInput("secreta")
        app.onNodeWithText("Entrar de todos modos").performScrollTo().performClick()
        esperar(if (nueva) "Ver TV en vivo" else "Seguir viendo")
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
        entrar()
        cargarCatalogos()
        esperar("Películas nuevas")
        captura("01-inicio")
        seccion("TV en vivo")
        esperar("Noticias 24")
        captura("02-tv-en-vivo")
    }

    @Test fun `peliculas, series y busqueda`() {
        entrar()
        seccion("Películas y series")
        esperar("Niebla")
        captura("03-peliculas")
        app.onNodeWithText("Series").performClick()
        esperar("Barrio Norte")
        captura("04-series")
    }

    @Test fun `fichas de pelicula`() {
        entrar()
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
        entrar()
        seccion("Películas y series")
        app.onNodeWithText("Series").performClick()
        esperar("Barrio Norte")
        app.onAllNodes(hasText("Guardianes de la costa")).onFirst().performClick()
        esperar("Viento del este")
        captura("07-ficha-serie")
        app.onNodeWithText("Temporada 2").assertIsSelected()
        app.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(hasText("Luz de bengala"))
        app.onNodeWithText("Luz de bengala").performScrollTo()
        captura("08-ficha-serie-capitulos")
    }

    private fun cargarCatalogos() {
        seccion("Películas y series")
        esperar("Los gatos del puerto")
        app.waitUntilAtLeastOneExists(hasText("Categorías") or hasContentDescription("Categorías"), 15_000)
        seccion("Series")
        esperar("Barrio Norte")
        app.waitUntilAtLeastOneExists(hasText("Categorías") or hasContentDescription("Categorías"), 15_000)
        seccion("Películas")
        seccion("Inicio")
    }

    @Test fun opcionesDePendientes() {
        entrar()
        val opciones = "Opciones de El faro de noviembre"
        app.onNodeWithContentDescription(opciones).performClick()
        app.onNodeWithText("Ver ficha").performClick()
        esperar("último farero")
        app.onNodeWithText("Leer más").performClick()
        app.onNodeWithText("Leer menos").assertExists()
        app.onNodeWithText("Volver").performClick()
        seccion("Películas y series")
        seccion("A medias")
        captura("21-a-medias")
        app.onNodeWithContentDescription(opciones).performClick()
        app.onNodeWithText("Quitar de Seguir viendo").performClick()
        app.onNodeWithText("Quitar").performClick()
        app.onNodeWithContentDescription(opciones).assertDoesNotExist()
        seccion("Inicio")
        app.onNodeWithText("Guardianes de la costa").assertExists()
    }

    @Test fun cuentaNueva() {
        entrar(nueva = true)
        cargarCatalogos()
        esperar("Series con novedades")
        captura("09-vacio")
        app.onNodeWithText("Ver películas y series").performClick()
        app.onNodeWithText("Buscar película").assertExists()
    }

    @Test fun errorDeFicha() {
        entrar()
        seccion("Películas y series")
        esperar("Buscar película")
        app.onNodeWithText("Buscar película").performTextInput("casa")
        esperar("Casa de sal")
        app.onNodeWithText("Casa de sal").performClick()
        esperar("Reintentar")
        app.onNodeWithText("Ver película").assertExists()
        captura("10-error")
    }

    @Test @Config(qualifiers = "w320dp-h640dp-port-xhdpi")
    fun chico() {
        entrar()
        cargarCatalogos()
        captura("11-chico")
        app.runOnIdle {
            val m = modelo
            app.activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                    TemaKumiki { App(m) }
                }
            }
        }
        esperar("Seguir viendo")
        captura("12-grande")
        seccion("Películas y series")
        captura("13-grande-cine")
        app.onNodeWithText("El faro de noviembre").performClick()
        esperar("Continuar")
        captura("14-grande-ficha")
    }

    @Test @Config(qualifiers = "w850dp-h392dp-land-xhdpi")
    fun horizontal() {
        entrar()
        cargarCatalogos()
        seccion("Películas y series")
        captura("15-horizontal")
        app.onNodeWithText("El faro de noviembre").performClick()
        esperar("último farero")
        captura("16-horizontal-ficha")
        val episodio = muestra.historial().seguirViendo.first { it.elemento.episodio }.elemento
        app.runOnIdle {
            app.activity.setContent {
                TemaKumiki {
                    Box(Modifier.fillMaxSize().background(Tinta.fondo).padding(12.dp)) {
                        BarraReproductor(episodio, true, true, false, {}, {}, {})
                    }
                }
            }
        }
        app.onNodeWithText("Siguiente capítulo").assertExists()
        app.onNodeWithContentDescription("Datos").assertExists()
        captura("17-barra-reproductor")
    }

    @Test @Config(qualifiers = "w800dp-h1280dp-port-mdpi")
    fun tableta() {
        entrar()
        cargarCatalogos()
        captura("18-tableta")
        seccion("Películas y series")
        captura("19-tableta-cine")
        app.onNodeWithText("Series").performClick()
        app.onNodeWithText("Guardianes de la costa").performClick()
        esperar("Viento del este")
        captura("20-tableta-ficha")
    }
}
