package tv.kumikitv.app

import java.io.Closeable
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.kumikitv.app.datos.Credenciales
import tv.kumikitv.app.datos.EnlaceCelular
import tv.kumikitv.app.datos.EnlaceTele

/** Pasar la cuenta del celular a la tele, con conexiones de verdad dentro de esta computadora. */
class EnlaceTest {
    private val abiertos = mutableListOf<Closeable>()
    private val codigos = LinkedBlockingQueue<String>()
    private val recibidas = LinkedBlockingQueue<Credenciales>()
    private val tele = EnlaceTele({ codigos.put(it ?: "nada") }, recibidas::put).also(abiertos::add)
    private val cuenta = Credenciales("http://tele.ejemplo:8080", "ana", "señal y clave ñ")

    @After fun cerrar() = abiertos.forEach { it.close() }

    private fun celular(puerto: Int = tele.puerto) = EnlaceCelular.conectar("127.0.0.1", puerto).also(abiertos::add)
    private fun mostrado() = codigos.poll(5, TimeUnit.SECONDS)

    @Test fun `la cuenta llega completa a la tele que muestra los numeros`() {
        val celular = celular()
        val codigo = mostrado()!!
        assertTrue(codigo, Regex("[0-9]{6}").matches(codigo))
        assertTrue(celular.coincide(codigo))
        celular.enviar(codigo, cuenta)
        assertTrue(celular.recibida())
        val llego = recibidas.poll(5, TimeUnit.SECONDS)!!
        assertEquals(listOf(cuenta.servidor, cuenta.usuario, cuenta.clave), listOf(llego.servidor, llego.usuario, llego.clave))
        assertEquals("nada", mostrado())
    }

    @Test fun `con otros numeros no se envia nada`() {
        val celular = celular()
        val otro = if (mostrado() == "000000") "000001" else "000000"
        assertFalse(celular.coincide(otro))
        assertTrue(runCatching { celular.enviar(otro, cuenta) }.isFailure)
        assertNull(recibidas.poll(300, TimeUnit.MILLISECONDS))
    }

    @Test fun `si alguien se mete en medio los numeros no coinciden`() {
        // El intruso hace de tele para el celular y de celular para la tele.
        val vistos = LinkedBlockingQueue<String>()
        val intruso = EnlaceTele({ vistos.put(it ?: "nada") }, recibidas::put).also(abiertos::add)
        val celular = celular(intruso.puerto)
        celular()
        val enLaTele = mostrado()!!
        assertNotEquals(vistos.poll(5, TimeUnit.SECONDS), enLaTele)
        assertFalse(celular.coincide(enLaTele))
    }

    @Test fun `la cuenta no viaja legible por la red`() {
        val paso = StringBuffer()
        val puente = ServerSocket(0).also(abiertos::add)
        thread(isDaemon = true) {
            val a = puente.accept(); val b = Socket("127.0.0.1", tele.puerto)
            for ((de, hacia) in listOf(a to b, b to a)) thread(isDaemon = true) {
                runCatching {
                    val parte = ByteArray(4096)
                    while (true) {
                        val n = de.getInputStream().read(parte)
                        if (n < 0) break
                        paso.append(String(parte, 0, n))
                        hacia.getOutputStream().write(parte, 0, n)
                    }
                }
                hacia.close()
            }
        }
        val celular = celular(puente.localPort)
        val codigo = mostrado()!!
        celular.enviar(codigo, cuenta)
        assertTrue(celular.recibida())
        recibidas.poll(5, TimeUnit.SECONDS)!!
        for (secreto in listOf("ejemplo", "ana\"", "clave", codigo)) assertFalse(secreto, secreto in paso)
    }

    @Test fun `mensajes raros no cierran la tele ni le quitan el turno a nadie`() {
        for (basura in listOf("GET / HTTP/1.1\r\n\r\n", "kumikitv1 \n", "kumikitv1 ***\n", "kumikitv1 AAAA\nAAAA AAAA\n", "x".repeat(9_000), "")) {
            Socket("127.0.0.1", tele.puerto).use {
                runCatching { it.getOutputStream().write(basura.toByteArray()); it.shutdownOutput(); it.getInputStream().readBytes() }
            }
        }
        assertNull(codigos.poll(200, TimeUnit.MILLISECONDS))
        assertTrue(celular().coincide(mostrado()!!))
    }

    @Test fun `al salir el celular la tele quita los numeros y espera a otro`() {
        val primero = celular()
        assertTrue(primero.coincide(mostrado()!!))
        primero.close()
        assertEquals("nada", mostrado())
        assertTrue(celular().coincide(mostrado()!!))
    }

    @Test fun `si la tele se cierra el celular se entera`() {
        val celular = celular()
        mostrado()
        tele.close()
        assertFalse(celular.recibida())
    }
}
