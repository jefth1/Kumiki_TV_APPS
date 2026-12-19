package tv.kumikitv.app

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Recorre la app completa contra un proveedor falso. Deja capturas en build/capturas. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w392dp-h850dp-port-xhdpi")
class PantallasTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val servidor = ServidorFalso()

    @After fun cerrar() = servidor.close()

    private fun captura(nombre: String) {
        app.waitForIdle()
        val archivo = File("build/capturas/$nombre.png").apply { parentFile!!.mkdirs() }
        archivo.outputStream().use {
            app.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun esperar(texto: String) = app.waitUntilAtLeastOneExists(hasText(texto, substring = true), 15_000)

    private fun entrar() {
        app.onNodeWithText("Servidor o enlace").performTextInput(servidor.url)
        app.onNodeWithText("Usuario").performTextInput("ana")
        app.onNodeWithText("Contraseña").performTextInput("secreta")
        captura("2-datos")
        app.onNodeWithText("Entrar de todos modos").performScrollTo().performClick()
    }

    /** Toca una sección del menú (el título de la cabecera puede repetir el mismo texto). */
    private fun seccion(nombre: String) {
        esperar("Inicio")
        app.onNode(hasText(nombre) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
    }

    @Test fun `filtra cada seccion por categoria y combina con busqueda`() {
        val categorias = (1..10).joinToString(",", "[", "]") {
            """{"category_id":$it,"category_name":"Grupo $it"}"""
        }
        fun filas(id: String) = (1..10).joinToString(",", "[", "]") {
            """{"$id":$it,"name":"Título $it","category_id":"$it"}"""
        }
        servidor.responder = { ruta ->
            200 to when {
                "get_live_categories" in ruta || "get_vod_categories" in ruta ||
                    "get_series_categories" in ruta -> categorias
                "get_live_streams" in ruta || "get_vod_streams" in ruta -> filas("stream_id")
                "get_series" in ruta -> filas("series_id")
                else -> """{"user_info":{"auth":1,"status":"Active"}}"""
            }
        }
        esperar("Entra a kumikiTV")
        entrar()
        seccion("TV en vivo")
        esperar("Categorías")
        if (app.onAllNodes(hasText("Entendido")).fetchSemanticsNodes().isNotEmpty()) {
            app.onNodeWithText("Entendido").performClick()
        }
        fun filtrar(n: Int) {
            esperar("Categorías")
            app.onNodeWithText("Categorías").performClick()
            esperar("Buscar categoría")
            if (n == 2) captura("9-categorias")
            app.onNodeWithText("Buscar categoría").performTextInput("grupo $n")
            app.onNodeWithText("Grupo $n").performClick()
            esperar("Título $n")
            app.onNodeWithText("Título 1").assertDoesNotExist()
        }
        filtrar(2)
        captura("10-filtrado")
        app.onNodeWithText("Buscar canal").performTextInput("titulo 3")
        esperar("No hay resultados")
        app.onNodeWithText("Borrar").performClick()
        esperar("Título 2")
        seccion("Películas y series")
        filtrar(3)
        app.onNodeWithText("Series").performClick()
        filtrar(4)
        seccion("TV en vivo")
        esperar("Grupo 2")
        app.onNodeWithText("Título 2").assertExists()
        app.onNodeWithText("Grupo 2").performClick()
        app.onNodeWithText("Todas las categorías").performClick()
        esperar("Título 1")
        app.onNodeWithText("Título 1").assertExists()
    }

    @Test fun `entra, busca y cambia a peliculas`() {
        servidor.responder = { ruta ->
            200 to when {
                "get_live_streams" in ruta -> """[{"num":1,"name":"Canal Uno","stream_id":1},{"num":2,"name":"Fútbol México","stream_id":2}]"""
                "get_vod_streams" in ruta -> """[{"name":"Película de prueba (2024)","stream_id":9,"container_extension":"mkv"}]"""
                else -> """{"user_info":{"auth":1,"status":"Active","allowed_output_formats":["ts"]}}"""
            }
        }
        esperar("Entra a kumikiTV")
        captura("1-entrar")
        entrar()
        seccion("TV en vivo")
        esperar("Canal Uno")
        app.onAllNodes(hasText("Entendido")).fetchSemanticsNodes().firstOrNull()?.let {
            app.onNodeWithText("Entendido").performClick()
        }
        captura("3-canales")
        app.onNodeWithText("Buscar canal").performTextInput("futbol")
        app.waitUntilDoesNotExist(hasText("Canal Uno"), 15_000)
        app.onNodeWithText("Fútbol México").assertExists()
        app.onNodeWithText("Borrar").performClick()
        seccion("Películas y series")
        esperar("Película de prueba")
        captura("4-peliculas")
    }

    @Test fun `series elimina la busqueda anterior y abre una ficha sin iniciar video`() {
        servidor.responder = { ruta ->
            200 to when {
                "get_live_streams" in ruta -> """[{"num":1,"name":"Canal Uno","stream_id":1}]"""
                "get_series" in ruta -> """[
                    {"name":"Horizonte","series_id":7,"genre":"Drama","plot":"Una noche junto al lago.","releaseDate":"2025-07-21"},
                    {"name":"La ciudad","series_id":8},{"name":"Montañas","series_id":9},
                    {"name":"Días de verano","series_id":10},{"name":"El último viaje","series_id":11}
                ]"""
                else -> """{"user_info":{"auth":1,"status":"Active"}}"""
            }
        }
        esperar("Entra a kumikiTV")
        entrar()
        seccion("TV en vivo")
        esperar("Canal Uno")
        app.onNodeWithText("Buscar canal").performTextInput("uno")
        seccion("Películas y series")
        app.onNodeWithText("Series").performClick()
        esperar("Horizonte")
        app.onAllNodes(hasText("Entendido")).fetchSemanticsNodes().firstOrNull()?.let {
            app.onNodeWithText("Entendido").performClick()
        }
        captura("7-series")
        app.onNodeWithText("Buscar serie").performTextInput("horizonte")
        app.waitUntilDoesNotExist(hasText("Montañas"), 15_000)
        app.onNodeWithText("Horizonte").performClick()
        esperar("Una noche junto al lago.")
        captura("8-ficha")
        app.onNodeWithText("Volver").performClick()
        seccion("TV en vivo")
        esperar("Canal Uno")
        assertTrue(servidor.pedidos.none { it.startsWith("/series/") })
    }

    @Test fun `un canal que falla se explica y deja volver`() {
        servidor.responder = { ruta ->
            when {
                "get_live_streams" in ruta -> 200 to """[{"num":1,"name":"Canal Uno","stream_id":1}]"""
                ruta.startsWith("/live/") -> 404 to ""
                else -> 200 to """{"user_info":{"auth":1,"status":"Active","allowed_output_formats":["m3u8","ts"]}}"""
            }
        }
        esperar("Entra a kumikiTV")
        entrar()
        seccion("TV en vivo")
        esperar("Canal Uno")
        app.onNodeWithText("Canal Uno").performClick()
        val limite = System.currentTimeMillis() + 60_000
        while (app.onAllNodes(hasText("no está disponible", substring = true)).fetchSemanticsNodes().isEmpty()) {
            check(System.currentTimeMillis() < limite) { "No apareció el mensaje. Pedidos: ${servidor.pedidos}" }
            org.robolectric.shadows.ShadowLooper.idleMainLooper(200, java.util.concurrent.TimeUnit.MILLISECONDS)
            Thread.sleep(50)
        }
        captura("6-canal-falla")
        // Probó los dos formatos antes de rendirse.
        assertTrue(servidor.pedidos.any { it.endsWith("/1.m3u8") })
        assertTrue(servidor.pedidos.any { it.endsWith("/1.ts") })
        app.onNodeWithText("Volver").performClick()
        app.onNodeWithText("Buscar canal").assertExists()
    }

    @Test fun `una clave mala se explica sin salir de la pantalla`() {
        servidor.responder = { 200 to """{"user_info":{"auth":0}}""" }
        esperar("Entra a kumikiTV")
        entrar()
        esperar("no son correctos")
        captura("5-error")
    }
}
