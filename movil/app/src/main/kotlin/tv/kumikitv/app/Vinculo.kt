package tv.kumikitv.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.Closeable
import java.io.IOException
import java.net.Inet4Address
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.kumikitv.app.datos.Credenciales
import tv.kumikitv.app.datos.EnlaceCelular
import tv.kumikitv.app.datos.EnlaceTele

/** Cómo se encuentran el celular y la tele en la red de la casa. */
internal interface Cercania {
    /** La tele avisa que está esperando. Null si no está conectada a una red de casa. */
    fun anunciar(puerto: Int): Closeable?
    /** El celular busca teles esperando. [alHallar] puede repetir la misma y llega en cualquier hilo. */
    fun buscar(alHallar: (servidor: String, puerto: Int) -> Unit): Closeable

    companion object {
        /** Se cambia en las pruebas, donde no hay red de casa. */
        var crear: (Context) -> Cercania = ::CercaniaNsd
    }
}

private class CercaniaNsd(private val contexto: Context) : Cercania {
    private val nsd = contexto.getSystemService(Context.NSD_SERVICE) as? NsdManager

    override fun anunciar(puerto: Int): Closeable? {
        val direccion = direccionEnCasa() ?: return null
        val aviso = NsdServiceInfo().apply {
            // La dirección va en el nombre: pedirla aparte («resolver») falla seguido en varias versiones de Android.
            serviceName = "kumikiTV-${direccion.hostAddress}-$puerto"
            serviceType = TIPO
            port = puerto
        }
        val escucha = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
        }
        return try {
            (nsd ?: return null).registerService(aviso, NsdManager.PROTOCOL_DNS_SD, escucha)
            Closeable { callar { nsd.unregisterService(escucha) } }
        } catch (_: RuntimeException) {
            null
        }
    }

    /** La del Wi-Fi o el cable, aunque haya una VPN encendida. */
    @Suppress("DEPRECATION")
    private fun direccionEnCasa(): Inet4Address? {
        val redes = contexto.getSystemService(ConnectivityManager::class.java)
        return redes.allNetworks.asSequence().filter { red ->
            redes.getNetworkCapabilities(red)?.run {
                !hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                    (hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
            } == true
        }.flatMap { redes.getLinkProperties(it)?.linkAddresses.orEmpty() }
            .map { it.address }.filterIsInstance<Inet4Address>().firstOrNull { it.isSiteLocalAddress }
    }

    override fun buscar(alHallar: (String, Int) -> Unit): Closeable {
        val escucha = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) {
                val (servidor, puerto) = NOMBRE.find(info.serviceName)?.destructured ?: return
                alHallar(servidor, puerto.toIntOrNull()?.takeIf { it in 1..65_535 } ?: return)
            }
            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onDiscoveryStarted(tipo: String) = Unit
            override fun onDiscoveryStopped(tipo: String) = Unit
            override fun onStartDiscoveryFailed(tipo: String, error: Int) = Unit
            override fun onStopDiscoveryFailed(tipo: String, error: Int) = Unit
        }
        callar { nsd?.discoverServices(TIPO, NsdManager.PROTOCOL_DNS_SD, escucha) }
        return Closeable { callar { nsd?.stopServiceDiscovery(escucha) } }
    }

    /** NsdManager lanza errores si el registro no llegó a empezar o ya terminó: no hay nada que hacer con ellos. */
    private inline fun callar(hacer: () -> Unit) {
        try { hacer() } catch (_: RuntimeException) { }
    }

    private companion object {
        const val TIPO = "_kumikitv._tcp"
        val NOMBRE = Regex("""^kumikiTV-(\d{1,3}(?:\.\d{1,3}){3})-(\d{1,5})""")
    }
}

/** En la tele: espera a que un celular le pase la cuenta. Todo en el hilo principal. */
class EsperaCelular internal constructor(
    private val contexto: Context, private val alcance: CoroutineScope, private val alRecibir: (Credenciales) -> Unit,
) {
    /** ¿Se puede entrar con el celular? False si la tele no está en una red de casa. */
    var disponible by mutableStateOf(false)
        private set
    /** Los números que hay que escribir en el celular; null mientras ninguno se conecta. */
    var codigo by mutableStateOf<String?>(null)
        private set
    private var trabajo: Job? = null

    fun empezar() {
        if (trabajo != null) return
        trabajo = alcance.launch {
            val principal = this
            // La red puede tardar en llegar, sobre todo al encender la tele.
            while (true) {
                var enlace: EnlaceTele? = null
                var aviso: Closeable? = null
                try {
                    withContext(Dispatchers.IO) {
                        try {
                            enlace = EnlaceTele({ numeros -> principal.launch { codigo = numeros } }, { c -> principal.launch { alRecibir(c) } })
                        } catch (_: IOException) { }
                    }
                    aviso = enlace?.let { Cercania.crear(contexto).anunciar(it.puerto) }
                    disponible = aviso != null
                    if (aviso != null) awaitCancellation() else delay(3_000)
                } finally {
                    aviso?.close()
                    enlace?.close()
                }
            }
        }
    }

    fun parar() {
        trabajo?.cancel()
        trabajo = null
        disponible = false
        codigo = null
    }
}

/** En el celular: busca teles que estén esperando y les pasa la cuenta. Todo en el hilo principal. */
class BusquedaTele internal constructor(
    private val contexto: Context, private val alcance: CoroutineScope, private val credenciales: () -> Credenciales?,
) {
    enum class Estado { BUSCANDO, TARDA, CODIGO, ENVIANDO, LISTO }

    var estado by mutableStateOf(Estado.BUSCANDO)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private val teles = mutableMapOf<String, EnlaceCelular>()
    private var elegida: EnlaceCelular? = null
    private var trabajo: Job? = null

    /** También sirve para buscar otra vez. */
    fun empezar() {
        parar()
        trabajo = alcance.launch {
            val intentos = mutableSetOf<String>()
            val busqueda = Cercania.crear(contexto).buscar { servidor, puerto ->
                launch { if (intentos.add("$servidor:$puerto")) atender("$servidor:$puerto", servidor, puerto) }
            }
            try {
                delay(10_000)
                if (estado == Estado.BUSCANDO) estado = Estado.TARDA
                awaitCancellation()
            } finally {
                busqueda.close()
            }
        }
    }

    private suspend fun atender(clave: String, servidor: String, puerto: Int) {
        var conectada: EnlaceCelular? = null
        try {
            withContext(Dispatchers.IO) {
                try { conectada = EnlaceCelular.conectar(servidor, puerto) } catch (_: IOException) { }
            }
            val tele = conectada ?: return
            teles[clave] = tele
            if (estado == Estado.BUSCANDO || estado == Estado.TARDA) estado = Estado.CODIGO
            val recibida = withContext(Dispatchers.IO) { tele.recibida() }
            teles.remove(clave)
            if (elegida === tele) {
                elegida = null
                if (recibida) {
                    estado = Estado.LISTO
                    trabajo?.cancel()
                    return
                }
                error = "La tele se desconectó. Vuelve a intentarlo."
                estado = Estado.CODIGO
            }
            if (teles.isEmpty() && estado == Estado.CODIGO) estado = Estado.TARDA
        } finally {
            conectada?.close()
        }
    }

    fun escribir(codigo: String) {
        if (estado != Estado.CODIGO) return
        val cuenta = credenciales() ?: return
        val tele = teles.values.firstOrNull { it.coincide(codigo) }
        if (tele == null) {
            error = "Esos números no coinciden. Revisa los que salen en la tele."
            return
        }
        error = null
        elegida = tele
        estado = Estado.ENVIANDO
        trabajo?.let { alcance.launch(it) {
            withContext(Dispatchers.IO) { try { tele.enviar(codigo, cuenta) } catch (_: IOException) { tele.close() } }
            // Si la tele se apagó sin avisar, nunca contestaría.
            delay(8_000)
            if (elegida === tele) tele.close()
        } }
    }

    fun olvidarError() { error = null }

    fun parar() {
        trabajo?.cancel()
        trabajo = null
        // Cerrar la conexión es lo que destraba a quien está leyendo de ella.
        teles.values.forEach { it.close() }
        teles.clear()
        elegida = null
        error = null
        estado = Estado.BUSCANDO
    }
}
