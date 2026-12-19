package tv.kumikitv.app.datos

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Sesión recordada, cifrada con una llave que no sale del almacén seguro de Android. */
class Sesion(contexto: Context) {
    private val archivo = File(contexto.noBackupFilesDir, "sesion.bin")

    fun guardar(c: Credenciales): Boolean = try {
        val datos = JsonArray(listOf(c.servidor, c.usuario, c.clave).map(::JsonPrimitive)).toString()
        val cifrador = Cipher.getInstance(CIFRADO).apply { init(Cipher.ENCRYPT_MODE, llave()) }
        archivo.writeBytes(cifrador.iv + cifrador.doFinal(datos.toByteArray()))
        true
    } catch (_: Exception) {
        borrar()
        false
    }

    fun cargar(): Credenciales? = try {
        if (!archivo.exists()) {
            null
        } else {
            val bytes = archivo.readBytes()
            val cifrador = Cipher.getInstance(CIFRADO).apply {
                init(Cipher.DECRYPT_MODE, llave(), GCMParameterSpec(128, bytes, 0, IV))
            }
            val (servidor, usuario, clave) = Json
                .parseToJsonElement(String(cifrador.doFinal(bytes, IV, bytes.size - IV)))
                .jsonArray.map { it.jsonPrimitive.content }
            Credenciales(servidor, usuario, clave)
        }
    } catch (_: Exception) {
        null
    }

    fun borrar() {
        archivo.delete()
    }

    private fun llave(): SecretKey {
        val almacen = KeyStore.getInstance(ALMACEN).apply { load(null) }
        (almacen.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ALMACEN).run {
            init(
                KeyGenParameterSpec.Builder(
                    ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val ALMACEN = "AndroidKeyStore"
        const val ALIAS = "kumikitv.sesion"
        const val CIFRADO = "AES/GCM/NoPadding"
        const val IV = 12
    }
}
