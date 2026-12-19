package tv.kumikitv.app

import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** Servidor HTTP mínimo en el propio equipo, para probar sin una cuenta real. */
class ServidorFalso : AutoCloseable {
    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val url = "http://127.0.0.1:${socket.localPort}"
    val pedidos = CopyOnWriteArrayList<String>()

    /** Imágenes o videos, si la prueba los necesita; null para responder con [responder]. */
    @Volatile var imagen: (String) -> ByteArray? = { null }
    @Volatile var aMitad: (() -> Unit)? = null
    @Volatile var responder: (String) -> Pair<Int, String> = { 200 to "{}" }

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val cliente = try { socket.accept() } catch (_: java.io.IOException) { break }
                // Cada petición en su hilo: una carátula cancelada a medias no detiene a las demás.
                thread(isDaemon = true) { try { atender(cliente) } catch (_: java.io.IOException) { } }
            }
        }
    }

    private fun atender(cliente: java.net.Socket) = cliente.use {
        val entrada = it.getInputStream().bufferedReader()
        val ruta = entrada.readLine()?.split(" ")?.getOrNull(1) ?: return@use
        while (!entrada.readLine().isNullOrEmpty()) Unit
        pedidos += ruta
        val foto = imagen(ruta)
        val (codigo, cuerpo) = if (foto != null) 200 to "" else responder(ruta)
        val bytes = foto ?: cuerpo.toByteArray()
        it.getOutputStream().run {
            write("HTTP/1.1 $codigo X\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
            val pausa = aMitad
            if (foto == null || pausa == null) write(bytes) else {
                val mitad = bytes.size / 2
                write(bytes, 0, mitad)
                flush()
                pausa()
                write(bytes, mitad, bytes.size - mitad)
            }
            flush()
        }
    }

    override fun close() = socket.close()
}
