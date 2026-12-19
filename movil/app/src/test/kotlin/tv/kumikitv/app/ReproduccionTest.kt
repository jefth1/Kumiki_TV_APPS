package tv.kumikitv.app

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import tv.kumikitv.app.datos.ArchivoHistorial
import tv.kumikitv.app.datos.Credenciales
import tv.kumikitv.app.datos.Elemento
import tv.kumikitv.app.datos.Tipo
import java.util.concurrent.TimeUnit

/** Reproduce un archivo de verdad (dos minutos en negro) para comprobar que se guarda y se retoma el avance. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReproduccionTest {
    private val servidor = ServidorFalso()
    private lateinit var escena: ActivityScenario<MainActivity>
    private lateinit var modelo: Modelo
    private val video = javaClass.getResource("/dos-minutos.mp4")!!.readBytes()
    private val pelicula = Elemento(Tipo.PELICULA, "9", "Niebla", "", "mkv")

    @Before fun entrar() {
        servidor.imagen = { ruta -> if (ruta.startsWith("/movie/") || ruta.startsWith("/series/")) video else null }
        servidor.responder = { ruta ->
            200 to when {
                "get_vod_info" in ruta -> """{"info":{"plot":"Un faro apagado."}}"""
                "get_series_info" in ruta -> """{"episodes":{"1":[{"id":"11","episode_num":1,"title":"Uno"},{"id":"12","episode_num":2,"title":"Dos"}]}}"""
                "action=" in ruta -> "[]"
                else -> """{"user_info":{"auth":1,"status":"Active"}}"""
            }
        }
        escena = ActivityScenario.launch(MainActivity::class.java)
        escena.onActivity { modelo = ViewModelProvider(it)[Modelo::class.java] }
        hasta("pedir los datos") { modelo.pantalla is Pantalla.Entrar }
        modelo.entrar(servidor.url, "ana", "secreta")
        hasta("entrar") { modelo.pantalla == Pantalla.Catalogo }
    }

    @After fun cerrar() {
        escena.close()
        servidor.close()
    }

    private fun hasta(que: String, condicion: () -> Boolean) {
        val limite = System.currentTimeMillis() + 25_000
        while (!condicion()) {
            check(System.currentTimeMillis() < limite) {
                "No se llegó a «$que». Posición ${modelo.reproduccion.jugador?.currentPosition}, estado " +
                    "${modelo.reproduccion.jugador?.playbackState}, fallo ${modelo.reproduccion.fallo}"
            }
            ShadowLooper.idleMainLooper(250, TimeUnit.MILLISECONDS)
            Thread.sleep(10)
        }
    }

    private val posicion get() = modelo.reproduccion.jugador?.currentPosition ?: 0

    @Test fun `una pelicula se retoma donde se dejo y sale de la fila al terminar`() {
        modelo.verPelicula(pelicula)
        hasta("avanzar 30 s") { posicion >= 30_000 }
        modelo.cerrarVideo()
        assertNull(modelo.reproduccion.jugador)
        val avance = modelo.historial.seguirViendo.single()
        assertTrue("guardó ${avance.posicion}", avance.posicion in 30_000..40_000)
        assertEquals(120_000.0, avance.duracion.toDouble(), 500.0)

        modelo.retomar(avance)
        hasta("retomar") { modelo.reproduccion.reproduciendo }
        assertTrue("retomó en $posicion", posicion >= avance.posicion)
        // Lo guardado sobrevive a cerrar la app.
        val carpeta = modelo.getApplication<Application>().noBackupFilesDir
        val cuenta = Credenciales.desde(servidor.url, "ana", "secreta")
        hasta("escribir en disco") { ArchivoHistorial(carpeta, cuenta).leer().seguirViendo.isNotEmpty() }

        hasta("terminar") { modelo.viendo == null }
        assertTrue(modelo.historial.seguirViendo.isEmpty())
        assertTrue(modelo.historial.de(pelicula)!!.visto)
    }

    @Test fun `retomar un capitulo desde el inicio encadena los que siguen`() {
        val uno = Elemento(Tipo.SERIE, "11", "Uno", "", "mkv", episodio = true, serie = "Faro", temporada = 1, capitulo = 1, serieId = "5")
        modelo.verCapitulo(uno)
        hasta("avanzar 20 s") { posicion >= 20_000 }
        modelo.cerrarVideo()
        modelo.retomar(modelo.historial.seguirViendo.single())
        hasta("cargar los que siguen") { modelo.reproduccion.haySiguiente }
        hasta("pasar solo al segundo") { modelo.reproduccion.actual?.id == "12" }
        assertNotNull("el primero quedó visto", modelo.historial.de(uno)?.takeIf { it.visto })
        assertEquals("Dos", modelo.historial.seguirViendo.single().elemento.nombre)
        assertNotNull(modelo.viendo)
        hasta("terminar la serie") { modelo.viendo == null }
        assertTrue(modelo.historial.seguirViendo.isEmpty())
    }
}
