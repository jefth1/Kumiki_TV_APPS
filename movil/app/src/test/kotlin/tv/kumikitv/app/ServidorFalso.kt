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

    @Volatile var responder: (String) -> Pair<Int, String> = { 200 to "{}" }

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val cliente = try { socket.accept() } catch (_: java.io.IOException) { break }
                cliente.use {
                    val entrada = it.getInputStream().bufferedReader()
                    val ruta = entrada.readLine()?.split(" ")?.getOrNull(1) ?: return@use
                    while (!entrada.readLine().isNullOrEmpty()) Unit
                    pedidos += ruta
                    val (codigo, cuerpo) = responder(ruta)
                    val bytes = cuerpo.toByteArray()
                    it.getOutputStream().run {
                        write("HTTP/1.1 $codigo X\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        write(bytes)
                        flush()
                    }
                }
            }
        }
    }

    override fun close() = socket.close()
}
