package tv.kumikitv.app

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/** Una versión más nueva que la instalada, tal como la describe `movil/version.json` en el repositorio. */
class VersionNueva internal constructor(
    val codigo: Int, val nombre: String, val novedades: List<String>,
    internal val archivo: URL, internal val sha256: String, val tamano: Long,
)

/**
 * Avisa cuando hay una versión nueva, la descarga y abre el instalador de Android, que es quien pide confirmar
 * y quien revisa que venga firmada con la misma llave. Todo en el hilo principal.
 */
class Actualizador internal constructor(private val app: Application, private val alcance: CoroutineScope) {
    enum class Estado { PENDIENTE, DESCARGANDO, LISTA, FALLO }

    /** Null si la app está al día o todavía no se sabe. */
    var nueva by mutableStateOf<VersionNueva?>(null)
        private set
    var estado by mutableStateOf(Estado.PENDIENTE)
        private set
    /** De 0 a 1, mientras se descarga. */
    var avance by mutableFloatStateOf(0f)
        private set
    /** La persona dijo «Ahora no»: no se le insiste hasta que abra la app otra vez. */
    var pospuesta by mutableStateOf(false)
        private set

    /** La persona ya tocó «Actualizar»: al terminar la descarga se abre el instalador. Por Wi-Fi puede empezar sin pedirlo. */
    var pedida by mutableStateOf(false)
        private set

    private val carpeta = File(app.cacheDir, "actualizacion")
    private val instalada = app.packageManager.getPackageInfo(app.packageName, 0).let(PackageInfoCompat::getLongVersionCode)
    private var revision: Job? = null
    private var revisada: Long? = null
    private var descarga: Job? = null

    /** Se puede llamar cada vez que la app vuelve a la pantalla: solo pregunta de vez en cuando. */
    fun revisar() {
        val origen = origen(app)
        val hace = revisada?.let { SystemClock.elapsedRealtime() - it }
        if (origen.isEmpty() || revision?.isActive == true || (hace != null && hace < CADA_MS)) return
        revision = alcance.launch {
            // Sin internet o con una respuesta rara no se molesta a nadie: se pregunta la próxima vez.
            val hallada = try {
                withContext(Dispatchers.IO) { leer(URL(origen)) }
            } catch (_: IOException) {
                return@launch
            } catch (_: RuntimeException) {
                return@launch
            }
            revisada = SystemClock.elapsedRealtime()
            withContext(Dispatchers.IO) { limpiar(hallada?.codigo) }
            if (hallada?.codigo == nueva?.codigo) return@launch
            descarga?.cancel()
            nueva = hallada
            pospuesta = false
            pedida = false
            estado = Estado.PENDIENTE
            if (hallada == null) return@launch
            if (withContext(Dispatchers.IO) { valida(hallada) }) estado = Estado.LISTA
            // Con datos del celular se espera a que la persona lo pida.
            else if (!app.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered) descargar(hallada)
        }
    }

    /** El botón «Actualizar». Si todavía no se descarga, lo hace y sigue solo. */
    fun actualizar() {
        val version = nueva ?: return
        pedida = true
        when (estado) {
            Estado.DESCARGANDO -> Unit
            Estado.PENDIENTE, Estado.FALLO -> descargar(version)
            Estado.LISTA -> instalar(version)
        }
    }

    fun posponer() { pospuesta = true }

    private fun descargar(version: VersionNueva) {
        estado = Estado.DESCARGANDO
        avance = 0f
        descarga = alcance.launch {
            val bien = withContext(Dispatchers.IO) {
                try {
                    bajar(version) { leido -> alcance.launch { if (nueva === version) avance = leido } }
                    true
                } catch (_: IOException) {
                    false
                }
            }
            estado = if (bien) Estado.LISTA else Estado.FALLO
            if (bien && pedida) instalar(version)
        }
    }

    private suspend fun bajar(version: VersionNueva, alAvanzar: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val parte = File(carpeta, "${version.codigo}.parte")
        try {
            carpeta.mkdirs()
            val suma = MessageDigest.getInstance("SHA-256")
            var total = 0L
            abrir(version.archivo).inputStream.use { entrada ->
                parte.outputStream().use { salida ->
                    val trozo = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val n = entrada.read(trozo)
                        if (n < 0) break
                        total += n
                        if (total > version.tamano) throw IOException("El archivo es más grande de lo anunciado")
                        suma.update(trozo, 0, n)
                        salida.write(trozo, 0, n)
                        alAvanzar(total.toFloat() / version.tamano)
                    }
                }
            }
            val sha = suma.digest().joinToString("") { "%02x".format(it) }
            if (!sha.equals(version.sha256, ignoreCase = true)) throw IOException("El archivo llegó dañado")
            if (!parte.renameTo(destino(version))) throw IOException("No se pudo guardar")
            if (!valida(version)) throw IOException("No es una versión de esta app")
        } finally {
            parte.delete()
        }
    }

    private fun destino(version: VersionNueva) = File(carpeta, "${version.codigo}.apk")

    private fun valida(version: VersionNueva): Boolean {
        if (!destino(version).exists()) return false
        val info = app.packageManager.getPackageArchiveInfo(destino(version).path, 0)
        val sirve = info != null && info.packageName == app.packageName &&
            PackageInfoCompat.getLongVersionCode(info) == version.codigo.toLong()
        if (!sirve) destino(version).delete()
        return sirve
    }

    private fun instalar(version: VersionNueva) {
        // Android puede vaciar la memoria temporal cuando falta espacio.
        if (!destino(version).exists()) return descargar(version)
        pedida = false
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.archivos", destino(version))
        val intento = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            app.startActivity(intento)
        } catch (_: ActivityNotFoundException) {
            estado = Estado.FALLO
        } catch (_: SecurityException) {
            estado = Estado.FALLO
        }
    }

    private fun limpiar(menos: Int?) {
        carpeta.listFiles()?.forEach { if (it.nameWithoutExtension != "$menos") it.delete() }
    }

    /** Null si la instalada ya es la más nueva, o si la nueva no sirve en este Android. */
    private fun leer(origen: URL): VersionNueva? {
        val texto = abrir(origen).inputStream.use { entrada ->
            val leido = entrada.leerHasta(MAXIMO_AVISO)
            String(leido)
        }
        val datos = Json.parseToJsonElement(texto).jsonObject
        val codigo = datos.getValue("codigo").jsonPrimitive.int
        val android = datos["android"]?.jsonPrimitive?.int ?: 0
        if (codigo <= instalada || Build.VERSION.SDK_INT < android) return null
        val archivo = URL(datos.getValue("archivo").jsonPrimitive.content)
        if (archivo.protocol != origen.protocol) throw IOException("La descarga no va protegida")
        return VersionNueva(
            codigo, datos.getValue("nombre").jsonPrimitive.content,
            datos["novedades"]?.jsonArray.orEmpty().map { it.jsonPrimitive.content },
            archivo, datos.getValue("sha256").jsonPrimitive.content, datos.getValue("tamano").jsonPrimitive.long,
        )
    }

    private fun abrir(direccion: URL) = (direccion.openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 20_000
        useCaches = false
        setRequestProperty("User-Agent", "kumikiTV")
        if (responseCode != 200) { disconnect(); throw IOException("Respuesta $responseCode") }
    }

    internal companion object {
        private const val CADA_MS = 3 * 60 * 60 * 1000L
        private const val MAXIMO_AVISO = 64 * 1024

        /** La dirección del aviso. Solo la versión oficial la trae: una de prueba no puede actualizarse con la oficial. */
        var origen: (Context) -> String = { contexto ->
            contexto.packageManager.getApplicationInfo(contexto.packageName, PackageManager.GET_META_DATA)
                .metaData?.getString("tv.kumikitv.versiones").orEmpty()
        }

        private fun InputStream.leerHasta(maximo: Int): ByteArray {
            val salida = ByteArrayOutputStream()
            val trozo = ByteArray(4096)
            while (true) {
                val n = read(trozo)
                if (n < 0) return salida.toByteArray()
                salida.write(trozo, 0, n)
                if (salida.size() > maximo) throw IOException("Respuesta demasiado larga")
            }
        }
    }
}
