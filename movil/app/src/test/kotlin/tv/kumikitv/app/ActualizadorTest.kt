package tv.kumikitv.app

import android.app.Application
import android.content.Intent
import android.content.pm.PackageInfo
import android.net.ConnectivityManager
import android.net.NetworkInfo
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.security.MessageDigest
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkInfo
import tv.kumikitv.app.Actualizador.Estado

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ActualizadorTest {
    private val servidor = ServidorFalso()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val alcance = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val apk = ByteArray(300_000) { (it * 7).toByte() }
    private val archivo = File(app.cacheDir, "actualizacion/999.apk")
    private var aviso = aviso()
    private val actualizador by lazy { Actualizador(app, alcance) }

    init {
        Actualizador.origen = { "${servidor.url}/version.json" }
        // FileProvider recuerda la carpeta de la app entre pruebas, y cada prueba tiene la suya.
        (FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.get(null) as MutableMap<*, *>).clear()
        servidor.responder = { ruta -> if (ruta == "/version.json") 200 to aviso else 404 to "" }
        servidor.imagen = { ruta -> if (ruta == "/k.apk") apk else null }
        paquete(app.packageName)
        red(ConnectivityManager.TYPE_WIFI)
    }

    @After fun cerrar() {
        Actualizador.origen = { "" }
        alcance.cancel()
        servidor.close()
    }

    private fun aviso(codigo: Int = 999, sha: String = suma(apk), android: Int = 24, url: String = "${servidor.url}/k.apk") =
        """{"codigo":$codigo,"nombre":"9.9.9","android":$android,"novedades":["Algo nuevo"],"archivo":"$url","sha256":"$sha","tamano":${apk.size},"de_mas":[1]}"""
    private fun suma(datos: ByteArray) = MessageDigest.getInstance("SHA-256").digest(datos).joinToString("") { "%02x".format(it) }
    private fun paquete(nombre: String) = shadowOf(app.packageManager).setPackageArchiveInfo(archivo.path,
        PackageInfo().apply { packageName = nombre; longVersionCode = 999 })
    @Suppress("DEPRECATION")
    private fun red(tipo: Int) = shadowOf(app.getSystemService(ConnectivityManager::class.java)).setActiveNetworkInfo(
        ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED, tipo, 0, true, NetworkInfo.State.CONNECTED))

    private fun hasta(que: String, listo: () -> Boolean) {
        val limite = System.nanoTime() + 8_000_000_000
        while (!listo()) {
            shadowOf(Looper.getMainLooper()).idle()
            if (System.nanoTime() > limite) fail("No llegó: $que. ${actualizador.nueva?.nombre} ${actualizador.estado} ${servidor.pedidos}")
            Thread.sleep(5)
        }
    }
    private fun reposo() = repeat(40) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
    private fun instalador(): Intent? = shadowOf(app).nextStartedActivity

    @Test fun `por Wi-Fi descarga sola y el boton abre el instalador`() {
        actualizador.revisar()
        hasta("la descarga") { actualizador.estado == Estado.LISTA }
        assertEquals("9.9.9", actualizador.nueva!!.nombre)
        assertTrue(apk.contentEquals(archivo.readBytes()))
        assertNull("No abre nada sin que la persona lo pida", instalador())
        actualizador.actualizar()
        val intento = instalador()!!
        assertEquals("application/vnd.android.package-archive", intento.type)
        assertEquals("content://${app.packageName}.archivos/actualizacion/999.apk", intento.dataString)
        assertTrue(intento.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }

    @Test fun `con datos del celular espera a que la persona lo pida`() {
        red(ConnectivityManager.TYPE_MOBILE)
        actualizador.revisar()
        hasta("el aviso") { actualizador.nueva != null }
        reposo()
        assertEquals(Estado.PENDIENTE, actualizador.estado)
        assertFalse("/k.apk" in servidor.pedidos)
        actualizador.actualizar()
        hasta("la descarga") { actualizador.estado == Estado.LISTA }
        reposo()
        assertNotNull("Sigue solo al terminar", instalador())
    }

    @Test fun `un archivo danado, ajeno o mas grande no se instala`() {
        val casos = listOf<() -> Unit>(
            { aviso = aviso(sha = "00") },
            { aviso = aviso(); paquete("otra.app") },
            { aviso = aviso().replace("\"tamano\":${apk.size}", "\"tamano\":1000"); paquete(app.packageName) },
        )
        for (caso in casos) {
            caso()
            val uno = Actualizador(app, alcance)
            uno.revisar()
            hasta("el fallo") { uno.estado == Estado.FALLO }
            assertFalse(archivo.exists())
            assertNull(instalador())
        }
    }

    @Test fun `al dia, sin internet o con una respuesta rara no molesta`() {
        for (texto in listOf(aviso(codigo = 1), aviso(android = 99), "<html>", "{}", "[]", aviso(url = "ftp://x/k.apk"), "x".repeat(90_000))) {
            aviso = texto
            val uno = Actualizador(app, alcance)
            uno.revisar()
            reposo()
            assertNull(texto.take(60), uno.nueva)
        }
        servidor.close()
        val uno = Actualizador(app, alcance)
        uno.revisar()
        reposo()
        assertNull(uno.nueva)
    }

    @Test fun `no pregunta a cada rato y Ahora no se respeta hasta la siguiente version`() {
        actualizador.revisar()
        hasta("la descarga") { actualizador.estado == Estado.LISTA }
        actualizador.posponer()
        repeat(3) { actualizador.revisar(); reposo() }
        assertEquals(1, servidor.pedidos.count { it == "/version.json" })
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofHours(4))
        assertTrue(SystemClock.elapsedRealtime() > Duration.ofHours(3).toMillis())
        actualizador.revisar()
        hasta("la segunda pregunta") { servidor.pedidos.count { it == "/version.json" } == 2 }
        reposo()
        assertTrue(actualizador.pospuesta)
        assertEquals("No la descarga dos veces", 1, servidor.pedidos.count { it == "/k.apk" })
    }

    @Test fun `al abrir ya actualizada borra lo descargado`() {
        archivo.parentFile!!.mkdirs()
        archivo.writeBytes(apk)
        aviso = aviso(codigo = 1)
        actualizador.revisar()
        hasta("limpiar") { !archivo.exists() }
    }

    @Test fun `las versiones de prueba no buscan actualizaciones`() {
        val info = app.packageManager.getApplicationInfo(app.packageName, android.content.pm.PackageManager.GET_META_DATA)
        assertEquals("", info.metaData?.getString("tv.kumikitv.versiones").orEmpty())
    }
}
