package tv.kumikitv.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.kumikitv.app.datos.AccesoRechazado
import tv.kumikitv.app.datos.CacheCatalogo
import tv.kumikitv.app.datos.Credenciales
import tv.kumikitv.app.datos.Cuenta
import tv.kumikitv.app.datos.Elemento
import tv.kumikitv.app.datos.ErrorProveedor
import tv.kumikitv.app.datos.Proveedor
import tv.kumikitv.app.datos.Sesion
import tv.kumikitv.app.datos.Temporada
import tv.kumikitv.app.datos.Tipo

sealed interface Pantalla {
    data object Cargando : Pantalla
    data class Entrar(val error: String? = null, val ocupado: Boolean = false) : Pantalla

    /** Hay sesión guardada, pero no se pudo contactar al proveedor. */
    data class SinConexion(val mensaje: String) : Pantalla
    data object Catalogo : Pantalla
}

data class Categoria(val id: String, val nombre: String, val elementos: List<Elemento>)

// Un canal puede pertenecer a varios grupos. Se indexa una vez, sin duplicar su ficha.
internal fun agrupar(elementos: List<Elemento>, nombres: Map<String, String>): List<Categoria> {
    val grupos = mutableMapOf<String, MutableList<Elemento>>()
    for (elemento in elementos) {
        for (id in elemento.categorias) grupos.getOrPut(id) { mutableListOf() }.add(elemento)
    }
    return (nombres.keys + grupos.keys).mapNotNull { id ->
        grupos[id]?.let { Categoria(id, nombres[id] ?: "Categoría $id", it) }
    }
}

sealed interface EstadoSerie {
    data object Cargando : EstadoSerie
    data class Lista(val temporadas: List<Temporada>) : EstadoSerie
    data class Error(val mensaje: String) : EstadoSerie
}

sealed interface EstadoLista {
    data object Cargando : EstadoLista
    data class Lista(val elementos: List<Elemento>, val categorias: List<Categoria> = emptyList()) : EstadoLista
    data class Error(val mensaje: String) : EstadoLista
}

class Modelo(app: Application) : AndroidViewModel(app) {
    private val sesion = Sesion(app)
    private var cargas = mutableMapOf<Tipo, Job>()
    private var cache: CacheCatalogo? = null
    private var precarga: Job? = null
    val reproduccion = Reproduccion(app)
    var series by mutableStateOf<Map<String, EstadoSerie>>(emptyMap())
        private set

    var pantalla by mutableStateOf<Pantalla>(Pantalla.Cargando)
        private set
    var tipo by mutableStateOf(Tipo.VIVO)
        private set
    var listas by mutableStateOf<Map<Tipo, EstadoLista>>(emptyMap())
        private set
    var viendo by mutableStateOf<Elemento?>(null)
        private set
    var aviso by mutableStateOf<String?>(null)
        private set
    var proveedor: Proveedor? = null
        private set
    var cuenta by mutableStateOf<Cuenta?>(null)
        private set
    var actualizandoCuenta by mutableStateOf(false)
        private set
    var errorCuenta by mutableStateOf<String?>(null)
        private set

    /** Versión instalada, por ejemplo «0.2.0» o «0.2.0-prueba». */
    val version: String = try {
        app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()
    } catch (_: Exception) {
        ""
    }

    init {
        reanudar()
    }

    fun reanudar() {
        pantalla = Pantalla.Cargando
        viewModelScope.launch {
            val guardada = withContext(Dispatchers.IO) { sesion.cargar() }
            if (guardada == null) pantalla = Pantalla.Entrar() else conectar(guardada, nueva = false)
        }
    }

    fun entrar(servidor: String, usuario: String, clave: String) {
        if ((pantalla as? Pantalla.Entrar)?.ocupado == true) return
        val credenciales = try {
            Credenciales.desde(servidor, usuario, clave)
        } catch (e: ErrorProveedor) {
            pantalla = Pantalla.Entrar(e.message)
            return
        }
        pantalla = Pantalla.Entrar(ocupado = true)
        viewModelScope.launch { conectar(credenciales, nueva = true) }
    }

    private suspend fun conectar(credenciales: Credenciales, nueva: Boolean) {
        val nuevo = Proveedor(credenciales)
        try {
            cuenta = withContext(Dispatchers.IO) { nuevo.cuenta() }
        } catch (e: ErrorProveedor) {
            pantalla = when {
                nueva || e is AccesoRechazado -> Pantalla.Entrar(e.message)
                else -> Pantalla.SinConexion(e.message.orEmpty())
            }
            return
        }
        proveedor = nuevo
        cache = CacheCatalogo(getApplication<Application>().cacheDir, credenciales)
        aviso = avisoVencimiento(cuenta)
        if (nueva) {
            val guardada = withContext(Dispatchers.IO) { sesion.guardar(credenciales) }
            if (!guardada) {
                aviso = listOfNotNull(
                    "Este celular no pudo recordar tu sesión. Tendrás que entrar otra vez al abrir la app.", aviso,
                ).joinToString("\n")
            }
        }
        listas = emptyMap()
        pantalla = Pantalla.Catalogo
        reproduccion.reconectar()
        elegir(Tipo.VIVO)
        // Películas y series se preparan en segundo plano: al cambiar de pestaña ya están listas.
        precarga?.cancel()
        precarga = viewModelScope.launch {
            for (otro in listOf(Tipo.PELICULA, Tipo.SERIE)) {
                while (listas[Tipo.VIVO] !is EstadoLista.Lista) {
                    if (listas[Tipo.VIVO] is EstadoLista.Error) return@launch
                    delay(300)
                }
                delay(800)
                if (listas[otro] == null) cargar(otro)
                cargas[otro]?.join()
            }
        }
    }

    private fun avisoVencimiento(cuenta: Cuenta?): String? {
        val dias = cuenta?.diasRestantes() ?: return null
        return when {
            dias !in 0..5 -> null
            dias == 0 -> "Tu cuenta vence hoy. Escribe a quien te la activó para renovarla."
            else -> "Tu cuenta vence en ${if (dias == 1) "1 día" else "$dias días"}. Escribe a quien te la activó para renovarla."
        }
    }

    /** Pide al proveedor el estado actual (vencimiento, pantallas en uso) para la pantalla de perfil. */
    fun actualizarCuenta() {
        val origen = proveedor ?: return
        if (actualizandoCuenta) return
        actualizandoCuenta = true
        errorCuenta = null
        viewModelScope.launch {
            try {
                cuenta = withContext(Dispatchers.IO) { origen.cuenta() }
            } catch (e: ErrorProveedor) {
                errorCuenta = e.message
            } finally {
                actualizandoCuenta = false
            }
        }
    }

    fun elegir(nuevo: Tipo) {
        tipo = nuevo
        if (listas[nuevo] == null || listas[nuevo] is EstadoLista.Error) cargar(nuevo)
    }

    fun cargar(cual: Tipo, forzar: Boolean = false) {
        val origen = proveedor ?: return
        val copia = cache
        cargas[cual]?.cancel()
        cargas[cual] = viewModelScope.launch {
            // Primero lo guardado en el celular; si tiene más de unas horas, se renueva por detrás.
            val guardado = if (forzar || copia == null) null else withContext(Dispatchers.IO) { copia.leer(cual) }
            if (guardado != null) {
                listas = listas + (cual to EstadoLista.Lista(guardado.elementos))
                val grupos = withContext(Dispatchers.Default) { agrupar(guardado.elementos, guardado.nombres) }
                listas = listas + (cual to EstadoLista.Lista(guardado.elementos, grupos))
                if (System.currentTimeMillis() - guardado.fecha < VIGENCIA_MS) return@launch
            } else {
                listas = listas + (cual to EstadoLista.Cargando)
            }
            // La lista se puede consultar aunque tarde o falle la petición de categorías.
            val nombres = async(Dispatchers.IO) {
                try {
                    origen.categorias(cual)
                } catch (_: ErrorProveedor) {
                    emptyMap()
                }
            }
            val elementos = try {
                withContext(Dispatchers.IO) { origen.catalogo(cual) }
            } catch (e: ErrorProveedor) {
                nombres.cancel()
                // Con una copia guardada en pantalla, un fallo al renovarla no debe borrar la lista.
                if (guardado == null) listas = listas + (cual to EstadoLista.Error(e.message.orEmpty()))
                return@launch
            }
            if (guardado == null) listas = listas + (cual to EstadoLista.Lista(elementos))
            val mapa = nombres.await()
            val categorias = withContext(Dispatchers.Default) { agrupar(elementos, mapa) }
            listas = listas + (cual to EstadoLista.Lista(elementos, categorias))
            withContext(Dispatchers.IO) { copia?.guardar(cual, elementos, mapa, System.currentTimeMillis()) }
        }
    }

    fun ver(elemento: Elemento) = verLista(listOf(elemento), 0)

    /** Capítulos en fila: la TV pasa sola al siguiente y se puede saltar sin cortar. */
    fun verLista(lista: List<Elemento>, inicio: Int) {
        val origen = proveedor ?: return
        reproduccion.reproducir(lista, inicio, origen, cuenta?.formatoVivo ?: "ts")
        reproduccion.enPantalla = true
        viendo = lista[inicio]
    }

    fun cerrarVideo() {
        viendo = null
        reproduccion.salirDePantalla()
    }

    /** Vuelve a la pantalla de lo que se está viendo en la TV. */
    fun volverAlVideo() {
        val actual = reproduccion.actual ?: return
        reproduccion.enPantalla = true
        viendo = actual
    }

    fun cargarSerie(serie: Elemento, forzar: Boolean = false) {
        val origen = proveedor ?: return
        val estado = series[serie.id]
        if (!forzar && (estado is EstadoSerie.Lista || estado == EstadoSerie.Cargando)) return
        series = series + (serie.id to EstadoSerie.Cargando)
        viewModelScope.launch {
            val nuevo = try {
                EstadoSerie.Lista(withContext(Dispatchers.IO) { origen.temporadas(serie) })
            } catch (e: ErrorProveedor) {
                EstadoSerie.Error(e.message.orEmpty())
            }
            series = series + (serie.id to nuevo)
        }
    }

    override fun onCleared() {
        reproduccion.liberar()
    }

    fun cerrarAviso() {
        aviso = null
    }

    fun salir() {
        precarga?.cancel()
        reproduccion.detener()
        series = emptyMap()
        cargas.values.forEach { it.cancel() }
        cargas.clear()
        sesion.borrar()
        cache = null
        val carpeta = getApplication<Application>().cacheDir
        viewModelScope.launch(Dispatchers.IO) { CacheCatalogo.borrarTodo(carpeta) }
        proveedor = null
        cuenta = null
        viendo = null
        aviso = null
        errorCuenta = null
        listas = emptyMap()
        pantalla = Pantalla.Entrar()
    }

    private companion object {
        const val VIGENCIA_MS = 6 * 60 * 60 * 1000L
    }
}
