package tv.kumikitv.app

import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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
import tv.kumikitv.app.datos.EnlaceCelular
import tv.kumikitv.app.datos.Tipo
import tv.kumikitv.app.ui.TemaKumiki
import tv.kumikitv.app.ui.Transmision
import tv.kumikitv.app.ui.tele.*

/** La app en una tele de 1080p, manejada solo con el control remoto. Capturas en build/capturas/tele. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch")
class TeleTest {
    // Antes de abrir la pantalla: una tele no tiene modo táctil, y con él Android no da foco.
    @get:Rule(order = 0) val sinTacto = object : ExternalResource() {
        override fun before() {
            InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
            Cercania.crear = { cerca }
        }
    }
    private val cerca = CercaniaFalsa()
    @get:Rule(order = 1) val aplicacion = AplicacionPorPrueba()
    @get:Rule(order = 2) val app = createAndroidComposeRule<MainActivity>()
    private val servidor = ServidorFalso()
    private val muestra = Muestra(servidor)
    private val modelo get() = ViewModelProvider(app.activity)[Modelo::class.java]

    @After fun cerrar() = servidor.close()

    private fun entrar(nueva: Boolean = false) {
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(app.activity).imageDecoderEnabled(false).build())
        hasta("el formulario") { modelo.pantalla is Pantalla.Entrar }
        val carpeta = modelo.getApplication<Application>().noBackupFilesDir
        if (!nueva) ArchivoHistorial(carpeta, Credenciales.desde(servidor.url, "ana", "secreta")).guardar(muestra.historial())
        app.runOnUiThread { modelo.entrar(servidor.url, "ana", "secreta") }
        hasta("el catálogo") { modelo.pantalla == Pantalla.Catalogo }
        // Los tres a la vez, a propósito: uno no debe borrar lo que cargó otro.
        app.runOnUiThread { Tipo.entries.forEach { if (modelo.listas[it] == null) modelo.cargar(it) } }
        hasta("los catálogos") { Tipo.entries.all { (modelo.listas[it] as? EstadoLista.Lista)?.categorias?.isNotEmpty() == true } }
        app.waitUntilAtLeastOneExists(hasText(if (nueva) "¿Qué quieres ver?" else "Seguir viendo"), 10_000)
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
        tecla(listOf(Key.DirectionDown))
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
        tecla(listOf(Key.DirectionRight, Key.DirectionCenter))
        app.waitUntilAtLeastOneExists(hasText("Noticias 24"), 5_000)
        captura("03-canales")
        tecla(listOf(Key.DirectionDown, Key.DirectionRight))
        assertTrue("Foco en canales: ${foco()}", "Noticias 24" in foco())
        captura("09-foco-canal")
        tecla(listOf(Key.DirectionCenter))
        assertEquals("Noticias 24", modelo.viendo?.nombre)
        tecla(listOf(Key.DirectionUp))
        assertEquals("Canal Puerto", modelo.viendo?.nombre)
        tecla(listOf(Key.ChannelDown, Key.ChannelDown))
        assertEquals("Retro TV", modelo.viendo?.nombre)
        captura("04-canal")
        tecla(listOf(Key.Eight))
        captura("10-numero")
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
        tecla(listOf(Key.DirectionRight, Key.DirectionRight, Key.DirectionCenter))
        app.waitUntilAtLeastOneExists(hasText("Marea roja en Tampico"), 5_000)
        captura("06-peliculas")
        tecla(listOf(Key.DirectionRight, Key.DirectionCenter))
        app.waitUntilAtLeastOneExists(hasText("Cerrar sesión"), 5_000)
        captura("07-cuenta")
        tecla(listOf(Key.DirectionLeft, Key.DirectionLeft, Key.DirectionLeft, Key.DirectionLeft, Key.DirectionCenter, Key.DirectionDown))
        app.onNode(hasSetTextAction()).performTextInput("luna")
        app.waitUntilAtLeastOneExists(hasText("Diecisiete lunas"), 5_000)
        app.onNodeWithText("Detective Luna").assertExists()
        captura("08-buscar")
    }

    private fun atras() {
        app.runOnUiThread { app.activity.onBackPressedDispatcher.onBackPressed() }
        reposo()
    }

    /** Lo primero es el celular; el formulario queda a un OK. */
    private fun escribirDatos() {
        hasta("entrar") { modelo.pantalla is Pantalla.Entrar }
        app.waitUntilAtLeastOneExists(hasText("Escribir mis datos"), 5_000)
        reposo()
        tecla(listOf(Key.DirectionCenter))
        app.waitUntilAtLeastOneExists(hasSetTextAction(), 5_000)
    }

    @Test fun `entrar con el control`() {
        escribirDatos()
        reposo()
        app.onAllNodes(hasSetTextAction())[0].assertIsFocused()
        captura("11-entrar")
        tecla(listOf(Key.DirectionDown, Key.DirectionDown))
        app.onAllNodes(hasSetTextAction())[2].assertIsFocused()
        tecla(listOf(Key.DirectionDown, Key.DirectionCenter))
        app.onNodeWithText("Escribe la dirección del servidor.").assertExists()
        captura("12-validacion")
    }

    @Test fun `cuenta nueva y volver al menu`() {
        entrar(nueva = true)
        captura("13-nueva")
        tecla(listOf(Key.DirectionDown, Key.DirectionCenter))
        assertEquals(Seccion.VIVO, modelo.seccion)
        tecla(listOf(Key.DirectionDown, Key.DirectionRight, Key.DirectionDown))
        assertTrue(foco(), "Deportes Uno" in foco())
        atras()
        assertTrue(foco(), "TV en vivo" in foco())
        atras()
        assertTrue(foco(), "Inicio" in foco())
    }

    @Test fun `foco en el centro y al final de una fila`() {
        entrar()
        tecla(List(3) { Key.DirectionDown } + List(3) { Key.DirectionRight })
        assertTrue(foco(), "Tren nocturno" in foco())
        captura("14-centro")
        tecla(List(12) { Key.DirectionRight })
        assertTrue(foco(), "El faro" in foco())
        captura("15-final")
        tecla(listOf(Key.DirectionCenter))
        hasta("ficha") { modelo.fichas.values.any { it is EstadoFicha.Lista } }
        reposo()
        assertTrue(foco(), "Continuar" in foco())
        captura("16-continuar")
        atras()
        assertTrue(foco(), "El faro" in foco())
        atras()
        assertTrue(foco(), "Inicio" in foco())
    }

    @Test fun `avance y seleccion de audio`() {
        val pelicula = muestra.historial().seguirViendo.first().elemento
        var idioma = ""
        val pistas = listOf(Pista("Español", true) {}, Pista("Inglés", false) { idioma = "Inglés" })
        val subtitulos = listOf(Pista("Sin subtítulos", true) {}, Pista("Español", false) {})
        app.runOnUiThread {
            app.activity.setContent {
                TemaKumiki {
                    Surface { Box(Modifier.fillMaxSize()) {
                        BandaVideo(pelicula, true, 3_725_000, 6_720_000, true, Modifier.align(Alignment.BottomStart))
                    } }
                }
            }
        }
        reposo()
        app.onNodeWithText("1:02:05").assertExists()
        captura("17-avance")
        app.runOnUiThread {
            app.activity.setContent {
                TemaKumiki {
                    Surface { Box(Modifier.fillMaxSize()) {
                        PanelPistas(pistas, subtitulos, true, Modifier.align(Alignment.CenterEnd), {}, {})
                    } }
                }
            }
        }
        reposo()
        tecla(List(3) { Key.DirectionDown })
        assertTrue(foco(), "Inglés" in foco())
        captura("18-audio")
        tecla(listOf(Key.DirectionCenter))
        assertEquals("Inglés", idioma)
    }

    @Test fun `error al retomar y regreso desde el panel`() {
        entrar()
        tecla(listOf(Key.DirectionDown, Key.DirectionCenter))
        hasta("error de video") { shadowOf(Looper.getMainLooper()).idleFor(250, TimeUnit.MILLISECONDS); modelo.reproduccion.fallo != null }
        reposo()
        app.onNodeWithText("Reintentar").assertExists()
        captura("19-error-video")
        tecla(listOf(Key.DirectionDown))
        assertTrue(foco(), "Volver al video" in foco())
        atras()
        assertNotNull(modelo.viendo)
        atras()
        assertTrue(foco(), "El faro" in foco())
    }

    @Test fun `carga y reintento desde inicio`() {
        val responder = servidor.responder
        val espera = CountDownLatch(1)
        servidor.responder = { ruta ->
            if ("get_live_streams" in ruta) { espera.await(15, TimeUnit.SECONDS); 500 to "" }
            else responder(ruta)
        }
        hasta("acceso") { modelo.pantalla is Pantalla.Entrar }
        app.runOnUiThread { modelo.entrar(servidor.url, "ana", "secreta") }
        app.waitUntilAtLeastOneExists(hasText("Cargando los canales…"), 8_000)
        captura("20-carga")
        espera.countDown()
        app.waitUntilAtLeastOneExists(hasText("Reintentar"), 5_000)
        tecla(List(2) { Key.DirectionDown })
        assertTrue(foco(), "Reintentar" in foco())
        captura("21-error")
        servidor.responder = responder
        tecla(listOf(Key.DirectionCenter))
        hasta("canales") { modelo.listas[Tipo.VIVO] is EstadoLista.Lista }
        reposo()
        assertTrue(foco(), "Inicio" in foco())
    }

    @Test fun `muchas categorias y temporadas`() {
        val responder = servidor.responder
        servidor.responder = { ruta ->
            when {
                "get_live_categories" in ruta -> 200 to (1..50).joinToString(",", "[", "]") {
                    """{"category_id":"$it","category_name":"Grupo $it"}"""
                }
                "get_live_streams" in ruta -> 200 to (1..1200).joinToString(",", "[", "]") {
                    """{"num":$it,"stream_id":$it,"name":"Señal $it","category_id":${(it-1)%50+1}}"""
                }
                "get_series_info" in ruta -> 200 to (1..20).joinToString(",", """{"episodes":{""", "}}") { t ->
                    (1..100).joinToString(",", "\"$t\":[", "]") {
                        """{"id":"${t*1000+it}","episode_num":$it,"title":"La primera guardia del último farero de la costa y la tormenta"}"""
                    }
                }
                else -> responder(ruta)
            }
        }
        entrar()
        tecla(listOf(Key.DirectionRight, Key.DirectionCenter) + List(12) { Key.DirectionDown } + Key.DirectionCenter)
        assertTrue(foco(), "Grupo 11" in foco())
        captura("22-categorias")
        tecla(listOf(Key.DirectionRight))
        assertTrue(foco(), "Señal 11" in foco())
        tecla(listOf(Key.DirectionLeft, Key.DirectionLeft))
        assertTrue(foco(), "TV en vivo" in foco())
        val serie = (modelo.listas[Tipo.SERIE] as EstadoLista.Lista).elementos.last().copy(nombre = "Una historia muy larga ".repeat(7))
        app.runOnUiThread { modelo.abrir(serie) }
        hasta("capítulos") { modelo.fichas[serie.clave] is EstadoFicha.Lista }
        reposo()
        tecla(listOf(Key.DirectionDown) + List(6) { Key.DirectionRight } + Key.DirectionCenter)
        assertTrue(foco(), "Temporada 7" in foco())
        tecla(List(4) { Key.DirectionDown })
        assertTrue(foco(), "E10" in foco())
        captura("23-capitulos")
        atras()
        assertTrue(foco(), "TV en vivo" in foco())
    }

    @Test fun `ficha sin datos y serie a medias`() {
        entrar()
        val pelicula = (modelo.listas[Tipo.PELICULA] as EstadoLista.Lista).elementos[7].copy(calificacion = null)
        app.runOnUiThread { modelo.abrir(pelicula) }
        hasta("ficha vacía") { modelo.fichas[pelicula.clave] is EstadoFicha.Lista }
        reposo()
        assertTrue(foco(), "Ver" in foco())
        captura("24-sin-datos")
        atras()
        val serie = (modelo.listas[Tipo.SERIE] as EstadoLista.Lista).elementos.first()
        app.runOnUiThread { modelo.abrir(serie) }
        hasta("serie") { modelo.fichas[serie.clave] is EstadoFicha.Lista }
        reposo()
        assertTrue(foco(), "Continuar T2 E2" in foco())
        tecla(List(2) { Key.DirectionDown })
        assertTrue(foco(), "E2" in foco())
        captura("25-vistos")
    }

    @Test fun `cambio de catalogo y vuelta desde la cuadricula`() {
        entrar()
        tecla(listOf(Key.DirectionRight, Key.DirectionRight, Key.DirectionCenter, Key.DirectionDown))
        assertTrue(foco(), "Películas" in foco())
        tecla(listOf(Key.DirectionRight, Key.DirectionCenter))
        assertEquals(Tipo.SERIE, modelo.cine)
        tecla(listOf(Key.DirectionDown, Key.DirectionRight))
        assertTrue(foco(), "Guardianes" in foco())
        tecla(listOf(Key.DirectionDown, Key.DirectionRight))
        assertTrue(foco(), "Horizonte" in foco())
        captura("26-series")
        atras()
        assertTrue(foco(), "Películas y series" in foco())
        tecla(listOf(Key.DirectionRight, Key.DirectionDown))
        assertTrue(foco(), "Actualizar catálogo" in foco())
        tecla(listOf(Key.DirectionCenter))
        hasta("el catálogo nuevo") { modelo.renovacion == Renovacion.LISTA }
        reposo()
        assertTrue("El foco no se pierde al actualizar: ${foco()}", "Actualizar catálogo" in foco())
        tecla(listOf(Key.DirectionDown))
        assertTrue(foco(), "Cerrar sesión" in foco())
        tecla(listOf(Key.DirectionCenter))
        assertTrue(foco(), "Cancelar" in foco())
        tecla(listOf(Key.DirectionRight))
        assertTrue(foco(), "Sí, cerrar sesión" in foco())
        atras()
        assertTrue(foco(), "Cerrar sesión" in foco())
        atras()
        assertTrue(foco(), "Tu cuenta" in foco())
    }

    @Test fun `buscar canal por numero con el control`() {
        entrar()
        tecla(listOf(Key.DirectionLeft, Key.DirectionDown, Key.DirectionCenter))
        app.onNode(hasSetTextAction()).assertIsFocused().performTextInput("12")
        app.waitUntilAtLeastOneExists(hasText("Retro TV"), 5_000)
        tecla(listOf(Key.DirectionDown))
        assertTrue(foco(), "Retro TV" in foco())
        tecla(listOf(Key.DirectionLeft))
        assertTrue(foco(), "Buscar" in foco())
    }

    @Test fun `escribir los tres datos y entrar`() {
        escribirDatos()
        reposo()
        val campos = app.onAllNodes(hasSetTextAction())
        tecla(listOf(Key.DirectionCenter))
        campos[0].performTextInput(servidor.url)
        campos[0].performImeAction()
        campos[1].assertIsFocused().performTextInput("ana")
        campos[1].performImeAction()
        campos[2].assertIsFocused().performTextInput("secreta")
        tecla(listOf(Key.DirectionDown))
        assertTrue(foco(), "Entrar de todos modos" in foco())
        tecla(listOf(Key.DirectionCenter))
        hasta("catálogo") { modelo.pantalla == Pantalla.Catalogo }
        app.waitUntilAtLeastOneExists(hasText("¿Qué quieres ver?"), 5_000)
        reposo()
        assertTrue(foco(), "Inicio" in foco())
    }

    @Test fun `el trailer devuelve el foco a la ficha`() {
        entrar()
        tecla(List(3) { Key.DirectionDown } + Key.DirectionCenter)
        val titulo = requireNotNull(modelo.detalle)
        app.waitUntilAtLeastOneExists(hasText("Tráiler"), 5_000)
        tecla(listOf(Key.DirectionRight))
        assertTrue(foco(), "Tráiler" in foco())
        val ficha = (modelo.fichas[titulo.clave] as EstadoFicha.Lista).detalle.ficha
        app.runOnUiThread { modelo.verTrailer(titulo, ficha.trailer) }
        reposo()
        assertTrue(foco(), "Volver" in foco())
        atras()
        assertNull(modelo.trailer)
        assertTrue(foco(), "Tráiler" in foco())
        atras()
        assertTrue(foco(), "Jaguar" in foco())
    }

    @Test fun `en un canal OK abre audio y subtitulos, y Atras regresa al video`() {
        entrar()
        val responder = servidor.responder
        // Un canal que tarda: ni video ni error mientras dura la prueba.
        servidor.responder = { ruta -> if (ruta.startsWith("/live/")) Thread.sleep(20_000); responder(ruta) }
        app.runOnUiThread { val lista = (modelo.listas[Tipo.VIVO] as EstadoLista.Lista).elementos; modelo.verCanal(lista[0], lista) }
        reposo()
        app.onNodeWithText("Volver al video").assertDoesNotExist()
        tecla(listOf(Key.DirectionCenter))
        app.onNodeWithText("Volver al video").assertExists()
        assertTrue("Foco en el panel: ${foco()}", "Volver al video" in foco())
        // Con el panel abierto, las flechas recorren el panel y no cambian de canal.
        tecla(listOf(Key.DirectionDown, Key.DirectionUp))
        assertEquals("Noticias 24", modelo.viendo?.nombre)
        atras()
        app.onNodeWithText("Volver al video").assertDoesNotExist()
        tecla(listOf(Key.DirectionUp))
        assertEquals("Canal Puerto", modelo.viendo?.nombre)
    }

    @Test fun `entra con la cuenta del celular sin escribir nada en la tele`() {
        hasta("entrar") { modelo.pantalla is Pantalla.Entrar }
        reposo()
        hasta("que la tele espere") { cerca.puerto != null && modelo.espera.disponible }
        reposo()
        app.onNodeWithText("Escribir mis datos").assertExists()
        assertTrue("Foco al abrir: ${foco()}", "Escribir mis datos" in foco())
        captura("27-entrar-celular")
        EnlaceCelular.conectar("127.0.0.1", cerca.puerto!!).use { celular ->
            hasta("los números") { modelo.espera.codigo != null }
            reposo()
            val codigo = modelo.espera.codigo!!
            app.onNodeWithText(codigo.chunked(3).joinToString(" ")).assertExists()
            captura("28-entrar-codigo")
            celular.enviar(codigo, Credenciales.desde(servidor.url, "ana", "secreta"))
            assertTrue(celular.recibida())
        }
        hasta("el catálogo") { modelo.pantalla == Pantalla.Catalogo }
        reposo()
        assertEquals("Al entrar ya no espera a nadie", null, cerca.puerto)
    }

    @Test fun `la alternativa conserva el foco en cada paso y al volver del formulario`() {
        escribirDatos()
        app.onNodeWithText("Atrás para usar tu celular").assertIsDisplayed()
        tecla(listOf(Key.DirectionDown, Key.DirectionDown, Key.DirectionDown, Key.DirectionCenter))
        app.onNodeWithText("Escribe la dirección del servidor.").assertIsDisplayed()
        atras()
        app.onNodeWithText("Escribe la dirección del servidor.").assertDoesNotExist()
        app.onNodeWithText("Escribir mis datos").assertIsFocused()
        captura("acceso/regreso")
        var escala by mutableFloatStateOf(1f)
        var disponible by mutableStateOf(false)
        var codigo by mutableStateOf<String?>(null)
        var estado by mutableStateOf(Pantalla.Entrar())
        app.runOnIdle {
            app.activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, escala)) {
                    TemaKumiki { Surface { ConCelular(estado, disponible, codigo) {} } }
                }
            }
        }
        fun ver(nombre: String) {
            reposo()
            app.onNodeWithText("Escribir mis datos").assertIsDisplayed().assertIsFocused()
            captura("acceso/${escala}-$nombre")
        }
        for (tamano in listOf(1f, 2f)) {
            escala = tamano
            disponible = false
            estado = Pantalla.Entrar()
            ver("sin-red")
            disponible = true
            ver("esperando")
            codigo = "078529"
            ver("numeros")
            codigo = null
            estado = Pantalla.Entrar(ocupado = true)
            ver("entrando")
            estado = Pantalla.Entrar(error = "No se pudo contactar con el servidor. Revisa tu internet y la dirección.")
            ver("error")
        }
    }

    @Test fun `tiempos y saltos`() {
        assertEquals("1:02:05", tiempo(3_725_000))
        assertEquals("0:00", tiempo(-5))
        assertEquals(listOf(10_000L, 30_000L, 60_000L), listOf(salto(0), salto(10), salto(40)))
    }

    @Test fun `actualizaciones con el control sin perder el foco`() {
        entrar()
        VersionFalsa(modelo, 999).use { version ->
            app.runOnIdle { modelo.actualizador.revisar() }
            app.waitUntilAtLeastOneExists(hasText("Ahora no"), 5_000)
            reposo()
            app.onNodeWithText("Inicio").assertIsFocused()
            captura("version/aviso")
            tecla(listOf(Key.DirectionDown))
            assertTrue(foco(), "El faro" in foco())
            atras()
            tecla(listOf(Key.DirectionUp))
            app.onNodeWithText("Actualizar").assertIsFocused()
            tecla(listOf(Key.DirectionRight, Key.DirectionCenter))
            app.onNodeWithText("Ahora no").assertDoesNotExist()
            app.onNodeWithText("Inicio").assertIsFocused()
            tecla(List(3) { Key.DirectionRight } + Key.DirectionDown)
            app.onNodeWithText("Actualizar catálogo").assertIsFocused()
            captura("version/cuenta")
            val responder = servidor.responder
            val espera = CountDownLatch(1)
            servidor.responder = {
                if ("get_live_streams" in it) { espera.await(12, TimeUnit.SECONDS); 500 to "" }
                else responder(it)
            }
            tecla(listOf(Key.DirectionCenter))
            app.onNodeWithText("Puedes seguir viendo", substring = true).assertIsDisplayed()
            captura("version/en-curso")
            espera.countDown()
            hasta("fallo") { modelo.renovacion == Renovacion.FALLO }
            reposo()
            app.onNodeWithText("No se actualizó todo", substring = true).assertIsDisplayed()
            captura("version/incompleto")
            servidor.responder = responder
            tecla(listOf(Key.DirectionCenter))
            hasta("catálogo") { modelo.renovacion == Renovacion.LISTA }
            reposo()
            app.onNodeWithText("Listo.", substring = true).assertIsDisplayed()
            app.onNodeWithText("Actualizar catálogo").assertIsFocused()
            captura("version/listo")
            version.falla = true
            tecla(listOf(Key.DirectionRight, Key.DirectionCenter))
            hasta("descarga") { modelo.actualizador.avance == .5f }
            reposo()
            app.onNodeWithText("Actualizando…").assertIsFocused()
            captura("version/descarga")
            version.continuar()
            hasta("fallo") { modelo.actualizador.estado == Actualizador.Estado.FALLO }
            reposo()
            app.onNodeWithText("Actualizar").assertIsFocused()
            captura("version/fallo")
            version.falla = false
            tecla(listOf(Key.DirectionCenter))
            hasta("instalación") { modelo.actualizador.estado == Actualizador.Estado.LISTA }
            reposo()
            app.onNodeWithText("Actualizar").assertIsFocused()
            version.comprobarInstalador()
            captura("version/instalar")
        }
    }

    @Test fun `actualizaciones al entrar y sin conexion`() {
        VersionFalsa(modelo, 998).use { version ->
            hasta("acceso") { modelo.pantalla is Pantalla.Entrar }
            app.runOnIdle { modelo.actualizador.revisar() }
            app.waitUntilAtLeastOneExists(hasText("Instalar versión nueva"), 5_000)
            reposo()
            app.onNodeWithText("Escribir mis datos").assertIsFocused()
            tecla(listOf(Key.DirectionRight))
            app.onNodeWithText("Instalar versión nueva").assertIsFocused()
            captura("version/acceso")
            tecla(listOf(Key.DirectionLeft, Key.DirectionCenter))
            app.onAllNodes(hasSetTextAction())[0].assertIsFocused()
            captura("version/formulario")
            app.runOnIdle {
                app.activity.setContent {
                    TemaKumiki { Surface { SinConexionTele(modelo.actualizador, modelo::reanudar, modelo::salir) } }
                }
            }
            app.waitUntilAtLeastOneExists(hasText("Entrar con otra cuenta"), 5_000)
            reposo()
            app.onNodeWithText("Reintentar").assertIsFocused()
            tecla(listOf(Key.DirectionRight))
            app.onNodeWithText("Instalar versión nueva").assertIsFocused()
            captura("version/sin-conexion")
            version.continuar()
            tecla(listOf(Key.DirectionCenter))
            hasta("instalación") { modelo.actualizador.estado == Actualizador.Estado.LISTA }
            reposo()
            version.comprobarInstalador()
        }
    }

    @Test fun `actualizaciones por wifi y acceso al aviso desde el menu`() {
        entrar(nueva = true)
        VersionFalsa(modelo, 997, wifi = true).use { version ->
            app.runOnIdle { modelo.actualizador.revisar() }
            hasta("descarga automática") { modelo.actualizador.avance == .5f }
            reposo()
            app.onNodeWithText("Inicio").assertIsFocused()
            tecla(listOf(Key.DirectionUp))
            app.onNodeWithText("Actualizar").assertIsFocused()
            captura("version/aviso-descarga")
            version.continuar()
            hasta("lista") { modelo.actualizador.estado == Actualizador.Estado.LISTA }
            reposo()
            app.onNodeWithText("Actualizar").assertIsFocused()
            captura("version/aviso-lista")
            tecla(listOf(Key.DirectionCenter))
            version.comprobarInstalador()
            tecla(listOf(Key.DirectionDown))
            app.onNodeWithText("Inicio").assertIsFocused()
            tecla(listOf(Key.DirectionRight, Key.DirectionDown, Key.DirectionRight))
            assertTrue(foco(), "Noticias 24" in foco())
        }
    }
}
