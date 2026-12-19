package tv.kumikitv.app

import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.imageDecoderEnabled
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.kumikitv.app.datos.ArchivoHistorial
import tv.kumikitv.app.datos.Credenciales
import tv.kumikitv.app.datos.Tipo
import tv.kumikitv.app.ui.Transmision
import tv.kumikitv.app.ui.tele.salto
import tv.kumikitv.app.ui.tele.tiempo
import java.io.File

/** La app en una tele de 1080p, manejada solo con el control remoto. Capturas en build/capturas/tele. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch")
class TeleTest {
    // Antes de abrir la pantalla: una tele no tiene modo táctil, y con él Android no da foco.
    @get:Rule(order = 0) val sinTacto = object : ExternalResource() {
        override fun before() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }
    @get:Rule(order = 1) val app = createAndroidComposeRule<MainActivity>()
    private val servidor = ServidorFalso()
    private val muestra = Muestra(servidor)
    private val modelo get() = ViewModelProvider(app.activity)[Modelo::class.java]

    @After fun cerrar() = servidor.close()

    private fun entrar() {
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(app.activity).imageDecoderEnabled(false).build())
        hasta("el formulario") { modelo.pantalla is Pantalla.Entrar }
        val carpeta = modelo.getApplication<Application>().noBackupFilesDir
        ArchivoHistorial(carpeta, Credenciales.desde(servidor.url, "ana", "secreta")).guardar(muestra.historial())
        app.runOnUiThread { modelo.entrar(servidor.url, "ana", "secreta") }
        hasta("el catálogo") { modelo.pantalla == Pantalla.Catalogo }
        // Los tres a la vez, a propósito: uno no debe borrar lo que cargó otro.
        app.runOnUiThread { Tipo.entries.forEach { if (modelo.listas[it] == null) modelo.cargar(it) } }
        hasta("los catálogos") { Tipo.entries.all { (modelo.listas[it] as? EstadoLista.Lista)?.categorias?.isNotEmpty() == true } }
        app.waitUntilAtLeastOneExists(hasText("Seguir viendo"), 10_000)
        app.runOnUiThread { modelo.cerrarAviso() }
        reposo()
    }

    /** Espera sin dibujar: pintar 1080p en cada vuelta haría la prueba muy lenta. */
    private fun hasta(que: String, listo: () -> Boolean) {
        val limite = System.nanoTime() + 12_000_000_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            if (listo()) return
            if (System.nanoTime() > limite) break
            Thread.sleep(15)
        }
        throw AssertionError("No llegó: $que. Foco en «${foco()}» de ${app.onAllNodes(isFocusable()).fetchSemanticsNodes().size}. Tacto=${app.activity.window.decorView.isInTouchMode} ventana=${app.activity.hasWindowFocus()}. " +
            "${modelo.pantalla} ${modelo.listas.map { (t, l) -> "$t=${(l as? EstadoLista.Lista)?.let { "${it.elementos.size}/${it.categorias.size}/${it.novedades.size}" } ?: l}" }}. Pedidos: ${servidor.pedidos.filter { "/img/" !in it }.map { it.substringAfter("action=", "cuenta") }}")
    }

    private fun reposo() { app.waitForIdle(); app.mainClock.advanceTimeBy(200); app.waitForIdle() }

    private fun tecla(teclas: List<Key>) = teclas.forEach { t ->
        app.onAllNodes(isRoot()).onLast().performKeyInput { pressKey(t) }
        reposo()
    }

    /** Textos de lo que tiene el foco. Vacío = el control no llega a nada, que en una tele es quedarse atorado. */
    private fun foco(): String = app.onAllNodes(isFocused()).fetchSemanticsNodes()
        .flatMap { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + n.config.getOrNull(SemanticsProperties.Text).orEmpty() }
        .joinToString(" | ")

    private fun captura(nombre: String) {
        repeat(12) { app.waitForIdle(); Thread.sleep(50); app.mainClock.advanceTimeBy(50) }
        File("build/capturas/tele/$nombre.png").apply { parentFile!!.mkdirs() }.outputStream().use {
            app.onAllNodes(isRoot()).onLast().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun `del inicio a una pelicula y de regreso al mismo lugar`() {
        entrar()
        assertFalse(Transmision.disponible(app.activity))
        assertTrue("Foco inicial: ${foco()}", "Inicio" in foco())
        captura("01-inicio")
        tecla(listOf(Key.DirectionRight))
        assertTrue("Foco en la fila: ${foco()}", "El faro de noviembre" in foco())
        tecla(listOf(Key.DirectionDown, Key.DirectionDown))
        val elegida = foco()
        assertTrue("Sin foco en las películas nuevas", elegida.isNotEmpty())
        tecla(listOf(Key.DirectionCenter))
        hasta("la ficha") { modelo.fichas.values.any { it is EstadoFicha.Lista } }
        assertNotNull(modelo.detalle)
        reposo()
        assertTrue("Foco en la ficha: ${foco()}", "Ver" in foco() || "Continuar" in foco())
        captura("02-ficha")
        // Nada de lo que hay debajo de la ficha debe recibir el control.
        tecla(listOf(Key.DirectionUp, Key.DirectionLeft, Key.DirectionDown, Key.DirectionDown))
        assertTrue("El foco se salió de la ficha: ${foco()}", listOf("Ver", "Continuar", "principio", "Tráiler").any { it in foco() })
        app.runOnUiThread { app.activity.onBackPressedDispatcher.onBackPressed() }
        reposo()
        assertNull(modelo.detalle)
        assertEquals(elegida, foco())
    }

    @Test fun `canales con el control`() {
        entrar()
        tecla(listOf(Key.DirectionDown, Key.DirectionCenter))
        app.waitUntilAtLeastOneExists(hasText("Noticias 24"), 5_000)
        captura("03-canales")
        tecla(listOf(Key.DirectionRight, Key.DirectionRight))
        assertTrue("Foco en canales: ${foco()}", "Noticias 24" in foco())
        tecla(listOf(Key.DirectionCenter))
        assertEquals("Noticias 24", modelo.viendo?.nombre)
        tecla(listOf(Key.DirectionUp))
        assertEquals("Canal Puerto", modelo.viendo?.nombre)
        tecla(listOf(Key.ChannelDown, Key.ChannelDown))
        assertEquals("Retro TV", modelo.viendo?.nombre)
        captura("04-canal")
        tecla(listOf(Key.Eight))
        hasta("el canal 8") { app.mainClock.advanceTimeBy(300); modelo.viendo?.nombre == "Fútbol Max" }
        app.runOnUiThread { app.activity.onBackPressedDispatcher.onBackPressed() }
        reposo()
        assertNull(modelo.viendo)
        assertTrue("Foco al volver: ${foco()}", "Noticias 24" in foco())
    }

    @Test fun `series y sus capitulos`() {
        entrar()
        app.runOnUiThread { modelo.abrir((modelo.listas[Tipo.SERIE] as EstadoLista.Lista).elementos.last()) }
        hasta("la ficha") { modelo.fichas.values.any { it is EstadoFicha.Lista } }
        reposo()
        assertTrue("Foco: ${foco()}", "Ver T1 E1" in foco())
        tecla(listOf(Key.DirectionDown))
        assertTrue("Temporadas: ${foco()}", "Temporada" in foco())
        tecla(listOf(Key.DirectionDown, Key.DirectionRight))
        assertTrue("Capítulos: ${foco()}", "E2" in foco())
        captura("05-serie")
        tecla(listOf(Key.DirectionCenter))
        assertEquals(2, modelo.viendo?.capitulo)
    }

    @Test fun `peliculas, busqueda y cuenta`() {
        entrar()
        tecla(listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionCenter))
        app.waitUntilAtLeastOneExists(hasText("Marea roja en Tampico"), 5_000)
        captura("06-peliculas")
        tecla(listOf(Key.DirectionDown, Key.DirectionCenter))
        app.waitUntilAtLeastOneExists(hasText("Cerrar sesión"), 5_000)
        captura("07-cuenta")
        tecla(listOf(Key.DirectionUp, Key.DirectionUp, Key.DirectionUp, Key.DirectionUp, Key.DirectionCenter))
        app.onNode(hasSetTextAction()).performTextInput("luna")
        app.waitUntilAtLeastOneExists(hasText("Diecisiete lunas"), 5_000)
        app.onNodeWithText("Detective Luna").assertExists()
        captura("08-buscar")
    }

    @Test fun `tiempos y saltos`() {
        assertEquals("1:02:05", tiempo(3_725_000))
        assertEquals("0:00", tiempo(-5))
        assertEquals(listOf(10_000L, 30_000L, 60_000L), listOf(salto(0), salto(10), salto(40)))
    }
}
