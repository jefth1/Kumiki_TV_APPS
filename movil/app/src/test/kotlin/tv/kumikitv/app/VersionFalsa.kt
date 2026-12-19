package tv.kumikitv.app

import android.app.Application
import android.content.Intent
import android.content.pm.PackageInfo
import android.net.ConnectivityManager
import android.net.NetworkInfo
import androidx.core.content.FileProvider
import org.junit.Assert.assertEquals
import androidx.lifecycle.ViewModelProvider
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkInfo
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

// Robolectric cambia de Application en cada prueba. La fábrica conserva la primera y su carpeta de descargas.
class AplicacionPorPrueba : ExternalResource() {
    override fun before() {
        ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance")
            .apply { isAccessible = true }.set(null, null)
    }
}

@Suppress("DEPRECATION")
internal class VersionFalsa(modelo: Modelo, private val codigo: Int, wifi: Boolean = false) : AutoCloseable {
    private val app = modelo.getApplication<Application>()
    private val origen = Actualizador.origen
    private val sitio = ServidorFalso()
    private val pausa = CountDownLatch(1)
    private val datos = ByteArray(262144) { it.toByte() }
    private val archivo = File(app.cacheDir, "actualizacion/$codigo.apk")
    @Volatile var falla = false

    init {
        Actualizador.origen = { "${sitio.url}/version.json" }
        (FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.get(null) as MutableMap<*, *>).clear()
        shadowOf(app.packageManager).setPackageArchiveInfo(archivo.path,
            PackageInfo().apply { packageName = app.packageName; longVersionCode = codigo.toLong() })
        shadowOf(app.getSystemService(ConnectivityManager::class.java)).setActiveNetworkInfo(
            ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED,
                if (wifi) ConnectivityManager.TYPE_WIFI else ConnectivityManager.TYPE_MOBILE,
                0, true, NetworkInfo.State.CONNECTED))
        val suma = MessageDigest.getInstance("SHA-256").digest(datos).joinToString("") { "%02x".format(it) }
        sitio.responder = { 200 to """{"codigo":$codigo,"nombre":"9.9.9","novedades":["Encuentra tus canales más rápido."],
            "archivo":"${sitio.url}/k.apk","sha256":"$suma","tamano":${datos.size}}""" }
        sitio.imagen = { if (it != "/k.apk") null else if (falla) ByteArray(datos.size) else datos }
        sitio.aMitad = { pausa.await(15, TimeUnit.SECONDS) }
    }

    fun continuar() = pausa.countDown()

    fun comprobarInstalador() {
        val intento = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intento?.action)
        assertEquals("content://${app.packageName}.archivos/actualizacion/$codigo.apk", intento?.dataString)
        assertEquals("application/vnd.android.package-archive", intento?.type)
    }

    override fun close() {
        continuar()
        Actualizador.origen = origen
        sitio.close()
    }
}
