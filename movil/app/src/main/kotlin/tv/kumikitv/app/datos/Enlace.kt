package tv.kumikitv.app.datos

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread
import kotlin.io.encoding.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/*
 * Pasa la cuenta del celular a la tele por la red de la casa, sin servidor de por medio.
 *
 *   celular → tele   resumen de (llave pública del celular + azar)
 *   tele → celular   llave pública de la tele + azar
 *   celular → tele   llave pública del celular + azar
 *   La tele muestra 6 números que salen de todo lo anterior; la persona los escribe en el celular.
 *   celular → tele   la cuenta, cifrada con la llave que solo ellos dos conocen
 *
 * Si alguien en la red se mete en medio, la tele y el celular calculan números distintos y el celular no envía nada.
 * El resumen del principio impide que esa persona pruebe llaves hasta que los números coincidan.
 */

private const val SALUDO = "kumikitv1"
private const val LISTO = "listo"
private const val ESPERA_SALUDO = 5_000
private const val ESPERA_CODIGO = 5 * 60_000
private const val IV = 12
internal const val LARGO_CODIGO = 6

private val azar = SecureRandom()

private fun azar(largo: Int) = ByteArray(largo).also(azar::nextBytes)

private fun resumen(vararg partes: ByteArray): ByteArray =
    MessageDigest.getInstance("SHA-256").apply { partes.forEach(::update) }.digest()

private fun parDeLlaves(): KeyPair =
    KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

/** Lo que los dos lados calculan igual solo si nadie cambió los mensajes en el camino. */
private class Acuerdo(propias: KeyPair, publicaAjena: ByteArray, dicho: ByteArray) {
    val codigo: String
    private val llave: SecretKeySpec

    init {
        val secreto = KeyAgreement.getInstance("ECDH").run {
            init(propias.private)
            doPhase(KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(publicaAjena)), true)
            generateSecret()
        }
        fun derivar(uso: String) = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(secreto, "HmacSHA256"))
            update(uso.toByteArray())
            doFinal(dicho)
        }
        llave = SecretKeySpec(derivar("cuenta"), "AES")
        val numero = derivar("codigo").take(8).fold(0L) { n, b -> (n shl 8) or (b.toLong() and 0xff) } ushr 1
        codigo = (numero % 1_000_000).toString().padStart(LARGO_CODIGO, '0')
    }

    fun cifrar(datos: ByteArray): ByteArray {
        val iv = azar(IV)
        return iv + Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.ENCRYPT_MODE, llave, GCMParameterSpec(128, iv))
            doFinal(datos)
        }
    }

    fun descifrar(datos: ByteArray): ByteArray = Cipher.getInstance("AES/GCM/NoPadding").run {
        init(Cipher.DECRYPT_MODE, llave, GCMParameterSpec(128, datos, 0, IV))
        doFinal(datos, IV, datos.size - IV)
    }
}

private fun Socket.decir(vararg partes: ByteArray) = decir(partes.joinToString(" ") { Base64.encode(it) })

private fun Socket.decir(texto: String) = getOutputStream().run { write("$texto\n".toByteArray()); flush() }

/** Un renglón corto. Del otro lado puede haber cualquier cosa: nunca se lee de más. */
private fun InputStream.renglon(): String {
    val texto = StringBuilder()
    while (true) {
        val c = read()
        if (c < 0) throw IOException("Se cerró la conexión")
        if (c == '\n'.code) return texto.toString()
        if (texto.length >= 4_096) throw IOException("Mensaje demasiado largo")
        texto.append(c.toChar())
    }
}

private fun partes(renglon: String, cuantas: Int): List<ByteArray> = renglon.split(' ').map { Base64.decode(it) }
    .also { if (it.size != cuantas) throw IOException("Mensaje incompleto") }

/** Lo que viene de la red y no se entiende es una conexión fallida, no un error de la app. */
private inline fun <T> entendible(leer: () -> T): T = try {
    leer()
} catch (e: GeneralSecurityException) {
    throw IOException(e)
} catch (e: RuntimeException) {
    // Según el aparato, una llave o un texto inválidos lanzan errores distintos.
    throw IOException(e)
}

/**
 * Lado de la tele. [alCodigo] recibe los números que hay que mostrar, o null cuando ya no hay un celular conectado.
 * Los avisos llegan en otro hilo.
 */
internal class EnlaceTele(
    private val alCodigo: (String?) -> Unit, private val alRecibir: (Credenciales) -> Unit,
) : Closeable {
    private val puerta = ServerSocket(0)
    private var celular: Socket? = null
    private var cerrado = false
    val puerto: Int get() = puerta.localPort

    init {
        thread(isDaemon = true, name = "Enlace") {
            while (!puerta.isClosed) {
                val conexion = try { puerta.accept() } catch (_: IOException) { break }
                try { atender(conexion) } catch (_: IOException) { conexion.close() }
            }
        }
    }

    private fun atender(conexion: Socket) {
        conexion.soTimeout = ESPERA_SALUDO
        val entrada = conexion.getInputStream()
        val acuerdo = entendible {
            val saludo = entrada.renglon()
            if (!saludo.startsWith("$SALUDO ")) throw IOException("No es kumikiTV")
            val (promesa) = partes(saludo.removePrefix("$SALUDO "), 1)
            val llaves = parDeLlaves()
            val mia = llaves.public.encoded
            val miAzar = azar(32)
            conexion.decir(mia, miAzar)
            val (suya, suAzar) = partes(entrada.renglon(), 2)
            if (!MessageDigest.isEqual(promesa, resumen(suya, suAzar))) throw IOException("El celular cambió su llave")
            Acuerdo(llaves, suya, resumen(suya, suAzar, mia, miAzar))
        }
        conexion.soTimeout = ESPERA_CODIGO
        synchronized(this) {
            if (cerrado) throw IOException("Ya no se espera a nadie")
            // Si alguien cierra la app del celular y la abre otra vez, vale la conexión nueva.
            celular?.close()
            celular = conexion
            alCodigo(acuerdo.codigo)
        }
        thread(isDaemon = true, name = "Enlace: celular") {
            val credenciales = try {
                entendible {
                    val datos = partes(entrada.renglon(), 1).single()
                    if (datos.size <= IV) throw IOException("Mensaje incompleto")
                    val (servidor, usuario, clave) = Json.parseToJsonElement(String(acuerdo.descifrar(datos)))
                        .jsonArray.map { it.jsonPrimitive.content }
                    Credenciales(servidor, usuario, clave).also { conexion.decir(LISTO) }
                }
            } catch (_: IOException) {
                null
            }
            conexion.close()
            val vigente = synchronized(this) {
                (celular === conexion && !cerrado).also { if (it) { celular = null; alCodigo(null) } }
            }
            if (vigente && credenciales != null) alRecibir(credenciales)
        }
    }

    override fun close() {
        puerta.close()
        synchronized(this) { cerrado = true; celular?.close(); celular = null }
    }
}

/** Lado del celular: una tele que está esperando y los números que debe estar mostrando. */
internal class EnlaceCelular private constructor(private val conexion: Socket, private val acuerdo: Acuerdo) : Closeable {
    fun coincide(codigo: String) = codigo == acuerdo.codigo

    /** Solo después de que la persona escribió los números que ve en la tele. */
    fun enviar(codigo: String, c: Credenciales) {
        check(coincide(codigo)) { "El código no es de esta tele" }
        val datos = JsonArray(listOf(c.servidor, c.usuario, c.clave).map(::JsonPrimitive)).toString()
        conexion.decir(acuerdo.cifrar(datos.toByteArray()))
    }

    /** Espera a que la tele diga que ya tiene la cuenta. False si se apagó, se salió o dejó de esperar. */
    fun recibida(): Boolean = try {
        conexion.getInputStream().renglon() == LISTO
    } catch (_: IOException) {
        false
    }

    override fun close() = conexion.close()

    companion object {
        fun conectar(servidor: String, puerto: Int): EnlaceCelular {
            val conexion = Socket()
            try {
                conexion.connect(InetSocketAddress(servidor, puerto), ESPERA_SALUDO)
                conexion.soTimeout = 2 * ESPERA_SALUDO
                return entendible {
                    val llaves = parDeLlaves()
                    val mia = llaves.public.encoded
                    val miAzar = azar(32)
                    conexion.decir("$SALUDO ${Base64.encode(resumen(mia, miAzar))}")
                    val (suya, suAzar) = partes(conexion.getInputStream().renglon(), 2)
                    conexion.decir(mia, miAzar)
                    conexion.soTimeout = 0
                    EnlaceCelular(conexion, Acuerdo(llaves, suya, resumen(mia, miAzar, suya, suAzar)))
                }
            } catch (e: IOException) {
                conexion.close()
                throw e
            }
        }
    }
}
