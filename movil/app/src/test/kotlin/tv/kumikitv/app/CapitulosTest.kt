package tv.kumikitv.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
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
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w392dp-h850dp-port-xhdpi")
class CapitulosTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val servidor = ServidorFalso()
    @After fun cerrar() = servidor.close()

    private fun esperar(texto: String, ms: Long = 15_000) =
        app.waitUntilAtLeastOneExists(hasText(texto, substring = true), ms)

    /** El reproductor trabaja en su propio hilo: se deja correr el reloj hasta ver el texto. */
    private fun esperarVideo(texto: String) {
        val limite = System.currentTimeMillis() + 60_000
        while (app.onAllNodes(hasText(texto, substring = true)).fetchSemanticsNodes().isEmpty()) {
            check(System.currentTimeMillis() < limite) { "No apareció «$texto». Pedidos: ${servidor.pedidos}" }
            ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS)
            Thread.sleep(50)
        }
    }

    @Test fun `una serie muestra capitulos, los encadena y salta al siguiente`() {
        servidor.responder = { ruta ->
            when {
                "get_series_info" in ruta -> 200 to """{"episodes":{"1":[
                    {"id":"11","episode_num":1,"title":"Piloto"},{"id":"12","episode_num":2,"title":"La tormenta"}],
                    "2":[{"id":"21","episode_num":1,"title":"Regreso"}]}}"""
                "get_series" in ruta -> 200 to """[{"name":"Horizonte","series_id":5,"plot":"Una noche junto al lago."}]"""
                "get_live_streams" in ruta -> 200 to """[{"num":1,"name":"Canal Uno","stream_id":1}]"""
                "action=" in ruta -> 200 to "[]"
                ruta.startsWith("/series/") -> 404 to ""
                else -> 200 to """{"user_info":{"auth":1,"status":"Active"}}"""
            }
        }
        esperar("Entra a kumikiTV")
        app.onNodeWithText("Servidor o enlace").performTextInput(servidor.url)
        app.onNodeWithText("Usuario").performTextInput("ana")
        app.onNodeWithText("Contraseña").performTextInput("secreta")
        app.onNodeWithText("Entrar de todos modos").performScrollTo().performClick()
        esperar("Ver películas y series")
        app.onNodeWithText("Ver películas y series").performClick()
        app.onNodeWithText("Series").performClick()
        esperar("Horizonte")
        app.onNodeWithText("Horizonte").performClick()
        esperar("La tormenta")
        app.onNodeWithText("Temporada 2").assertExists()
        app.onNodeWithText("La tormenta").performScrollTo().performClick()
        // El capítulo no existe en el servidor falso: el error ofrece pasar al siguiente sin salir.
        esperarVideo("Este capítulo no está disponible")
        app.onNodeWithText("Horizonte · T1 E2").assertExists()
        app.onAllNodesWithText("Siguiente capítulo")[0].performClick()
        esperarVideo("Horizonte · T2 E1")
        esperarVideo("Este capítulo no está disponible")
        // Último de la fila: ya no hay siguiente.
        check(app.onAllNodes(hasText("Siguiente capítulo")).fetchSemanticsNodes().isEmpty())
        // Al salir del video se vuelve a la ficha de la serie, y de ahí al catálogo.
        app.onNodeWithText("Volver").performClick()
        esperar("Temporada 2")
        app.onNodeWithText("Volver").performClick()
        esperar("Buscar serie")
    }

    @Test fun `una fila larga se carga por partes y llega hasta el ultimo capitulo`() {
        val capitulos = (1..8).joinToString(",") { """{"id":"${100 + it}","episode_num":$it,"title":"Parte $it"}""" }
        servidor.responder = { ruta ->
            when {
                "get_series_info" in ruta -> 200 to """{"episodes":{"1":[$capitulos]}}"""
                "get_series" in ruta -> 200 to """[{"name":"Larga","series_id":9}]"""
                "get_live_streams" in ruta -> 200 to """[{"num":1,"name":"Canal Uno","stream_id":1}]"""
                "action=" in ruta -> 200 to "[]"
                ruta.startsWith("/series/") -> 404 to ""
                else -> 200 to """{"user_info":{"auth":1,"status":"Active"}}"""
            }
        }
        esperar("Entra a kumikiTV")
        app.onNodeWithText("Servidor o enlace").performTextInput(servidor.url)
        app.onNodeWithText("Usuario").performTextInput("ana")
        app.onNodeWithText("Contraseña").performTextInput("secreta")
        app.onNodeWithText("Entrar de todos modos").performScrollTo().performClick()
        esperar("Ver películas y series")
        app.onNodeWithText("Ver películas y series").performClick()
        app.onNodeWithText("Series").performClick()
        esperar("Larga")
        app.onNodeWithText("Larga").performClick()
        esperar("Parte 1")
        app.onNodeWithText("Parte 1").performScrollTo().performClick()
        for (n in 2..8) {
            esperarVideo("no está disponible")
            app.onAllNodesWithText("Siguiente capítulo")[0].performClick()
            esperarVideo("Larga · T1 E$n")
        }
        esperarVideo("no está disponible")
        check(app.onAllNodes(hasText("Siguiente capítulo")).fetchSemanticsNodes().isEmpty())
    }
}
