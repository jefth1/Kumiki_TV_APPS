package tv.kumikitv.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.kumikitv.app.datos.AccesoRechazado
import tv.kumikitv.app.datos.ArchivoHistorial
import tv.kumikitv.app.datos.Avance
import tv.kumikitv.app.datos.CacheCatalogo
import tv.kumikitv.app.datos.Credenciales
import tv.kumikitv.app.datos.Cuenta
import tv.kumikitv.app.datos.Detalle
import tv.kumikitv.app.datos.Elemento
import tv.kumikitv.app.datos.ErrorProveedor
import tv.kumikitv.app.datos.Historial
import tv.kumikitv.app.datos.Proveedor
import tv.kumikitv.app.datos.Sesion
import tv.kumikitv.app.datos.Tipo
import tv.kumikitv.app.datos.normalizar
import tv.kumikitv.app.datos.sinAnio
import tv.kumikitv.app.ui.Transmision

sealed interface Pantalla {
    data object Cargando : Pantalla
    data class Entrar(val error: String? = null, val ocupado: Boolean = false) : Pantalla

    /** Hay sesión guardada, pero no se pudo contactar al proveedor. */
    data class SinConexion(val mensaje: String) : Pantalla
    data object Catalogo : Pantalla
}

enum class Renovacion { EN_CURSO, LISTA, FALLO }

/** Las secciones del menú. Películas y series comparten una. */
enum class Seccion { INICIO, VIVO, CINE }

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

private val ADULTOS = Regex("xxx|adult|porn|erotic|hentai|\\+ ?18|18 ?\\+")

/** Lo último que agregó el proveedor, con carátula y sin nada para adultos: se muestra en el inicio de la casa. */
internal fun novedades(elementos: List<Elemento>, nombres: Map<String, String>, cuantas: Int = 24): List<Elemento> {
    val adultos = nombres.filterValues { ADULTOS.containsMatchIn(normalizar(it)) }.keys
    return elementos.asSequence()
        .filter { it.agregado > 0 && it.imagen.isNotEmpty() && !it.adultos && it.categorias.none(adultos::contains) }
        .sortedByDescending { it.agregado }.take(cuantas).toList()
}

/** Descripción, calificación y tráiler de una película o serie; en series, también sus capítulos. */
sealed interface EstadoFicha {
    data object Cargando : EstadoFicha
    data class Lista(val detalle: Detalle) : EstadoFicha
    data class Error(val mensaje: String) : EstadoFicha
}

data class Trailer(val titulo: String, val video: String)

sealed interface EstadoLista {
    data object Cargando : EstadoLista
    data class Lista(
        val elementos: List<Elemento>, val categorias: List<Categoria> = emptyList(),
        /** Agregado recientemente, para el inicio. Vacío hasta que llegan las categorías. */
        val novedades: List<Elemento> = emptyList(),
    ) : EstadoLista
    data class Error(val mensaje: String) : EstadoLista
}

class Modelo(app: Application) : AndroidViewModel(app) {
    private val sesion = Sesion(app)
    private var cargas = mutableMapOf<Tipo, Job>()
    private var cache: CacheCatalogo? = null
    private var precarga: Job? = null
    private var archivo: ArchivoHistorial? = null
    /** Aparte del ciclo de la pantalla, y de uno en uno: lo último que se vio se guarda aunque se cierre la app. */
    private val escritura = CoroutineScope(Dispatchers.IO.limitedParallelism(1))

    val actualizador = Actualizador(app, viewModelScope)
    /** En la tele: entrar con la cuenta que ya está en un celular. */
    val espera = EsperaCelular(app, viewModelScope) { entrar(it.servidor, it.usuario, it.clave) }
    /** En el celular: la búsqueda de teles, mientras está abierta. */
    var busquedaTele by mutableStateOf<BusquedaTele?>(null)
        private set

    private val escucha: Reproduccion.Escucha = object : Reproduccion.Escucha {
        override fun alAvanzar(elemento: Elemento, posicion: Long, duracion: Long, siguiente: Elemento?) =
            recordar(historial.anotar(elemento, posicion, duracion, siguiente, System.currentTimeMillis()))
        override fun alSonar(elemento: Elemento) {
            if (elemento.tipo == Tipo.VIVO) recordar(historial.anotarCanal(elemento))
        }
        override fun alTerminar() {
            if (viendo != null && reproduccion.enTv == null) cerrarVideo()
        }
        override fun buscar(clave: String) = historial.avances[clave]?.elemento
    }

    /** Lo que esta cuenta ha visto: «Seguir viendo», avances por capítulo y canales recientes. */
    var historial by mutableStateOf(Historial())
        private set

    /** Películas y series: puede pasar a la TV. */
    val reproduccion: Reproduccion = Reproduccion(app, conTv = true, escucha)
    /** Canales: siempre en el celular. */
    private val enVivo: Reproduccion = Reproduccion(app, conTv = Transmision.CANALES_EN_TV, escucha)
    /** El reproductor que le toca a lo que se está viendo. */
    fun reproductorDe(elemento: Elemento): Reproduccion = if (elemento.tipo == Tipo.VIVO) enVivo else reproduccion

    var fichas by mutableStateOf<Map<String, EstadoFicha>>(emptyMap())
        private set
    /** Película o serie con la ficha abierta. */
    var detalle by mutableStateOf<Elemento?>(null)
        private set
    var trailer by mutableStateOf<Trailer?>(null)
        private set

    var seccion by mutableStateOf(Seccion.INICIO)
        private set
    /** Dentro de «Películas y series», cuál de las dos se está viendo. */
    var cine by mutableStateOf(Tipo.PELICULA)
        private set

    var pantalla by mutableStateOf<Pantalla>(Pantalla.Cargando)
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
    /** Cómo va «Actualizar catálogo»; null si no se ha pedido. */
    var renovacion by mutableStateOf<Renovacion?>(null)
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
        val guardado = ArchivoHistorial(getApplication<Application>().noBackupFilesDir, credenciales)
        historial = withContext(Dispatchers.IO) { guardado.leer() }
        archivo = guardado
        aviso = avisoVencimiento(cuenta)
        if (nueva) {
            val guardada = withContext(Dispatchers.IO) { sesion.guardar(credenciales) }
            if (!guardada) {
                aviso = listOfNotNull(
                    "No se pudo recordar tu sesión en ${if (esTele(getApplication())) "esta tele" else "este celular"}. Tendrás que entrar otra vez al abrir la app.", aviso,
                ).joinToString("\n")
            }
        }
        listas = emptyMap()
        pantalla = Pantalla.Catalogo
        reproduccion.reconectar()
        seccion = Seccion.INICIO
        cargar(Tipo.VIVO)
        // Películas y series se preparan en segundo plano: al cambiar de sección ya están listas.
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

    fun entrarEnTele() {
        busquedaTele = BusquedaTele(getApplication(), viewModelScope) { proveedor?.credenciales }
    }

    fun cerrarEntrarEnTele() {
        busquedaTele?.parar()
        busquedaTele = null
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

    fun irA(nueva: Seccion) {
        seccion = nueva
        when (nueva) {
            Seccion.INICIO -> Unit
            Seccion.VIVO -> asegurar(Tipo.VIVO)
            Seccion.CINE -> asegurar(cine)
        }
    }

    /** Dentro de «Películas y series»: cambia entre una y otra, y abre la sección si hace falta. */
    fun elegirCine(tipo: Tipo) {
        if (tipo == Tipo.VIVO) return
        cine = tipo
        irA(Seccion.CINE)
    }

    fun asegurar(tipo: Tipo) {
        if (listas[tipo] == null || listas[tipo] is EstadoLista.Error) cargar(tipo)
    }

    fun cargar(cual: Tipo) {
        cargas[cual]?.cancel()
        cargas[cual] = viewModelScope.launch { traer(cual, renovar = false) }
    }

    /** Pide otra vez canales, películas y series. Lo que ya estaba en pantalla se queda hasta que llega lo nuevo. */
    fun actualizarCatalogo() {
        val origen = proveedor ?: return
        if (renovacion == Renovacion.EN_CURSO) return
        renovacion = Renovacion.EN_CURSO
        precarga?.cancel()
        viewModelScope.launch {
            var todas = true
            // De una en una: pedir las tres juntas ahoga a las cajas de TV con poca memoria.
            for (cual in Tipo.entries) {
                cargas[cual]?.cancel()
                var bien = false
                cargas[cual] = launch { bien = traer(cual, renovar = true) }
                cargas[cual]?.join()
                if (proveedor !== origen) return@launch
                if (!bien) todas = false
            }
            // Las fichas guardan los capítulos de cada serie: sin esto, los nuevos no aparecerían.
            fichas = fichas.filterKeys { it == detalle?.clave }
            renovacion = if (todas) Renovacion.LISTA else Renovacion.FALLO
        }
    }

    /** Al cerrar el perfil, para que la próxima vez no diga «Listo» por algo de hace horas. */
    fun olvidarRenovacion() {
        if (renovacion != Renovacion.EN_CURSO) renovacion = null
    }

    /** Devuelve false si no se pudo traer del servidor. */
    private suspend fun traer(cual: Tipo, renovar: Boolean): Boolean = coroutineScope {
        val origen = proveedor ?: return@coroutineScope false
        val copia = cache
        val enPantalla = renovar && listas[cual] is EstadoLista.Lista
        // Primero lo guardado en el celular; si tiene más de unas horas, se renueva por detrás.
        val guardado = if (renovar || copia == null) null else withContext(Dispatchers.IO) { copia.leer(cual) }
        if (guardado != null) {
            listas = listas + (cual to EstadoLista.Lista(guardado.elementos))
            // Primero se prepara y luego se lee `listas`: si se lee antes de esperar, se pisa lo que otro catálogo cargó entretanto.
            val lista = preparar(guardado.elementos, guardado.nombres)
            listas = listas + (cual to lista)
            if (System.currentTimeMillis() - guardado.fecha < VIGENCIA_MS) return@coroutineScope true
        } else if (!enPantalla) {
            listas = listas + (cual to EstadoLista.Cargando)
        }
        // La lista se puede consultar aunque tarde o falle la petición de categorías. Si falla, valen los nombres de antes.
        val conocidos = guardado?.nombres
            ?: (listas[cual] as? EstadoLista.Lista)?.categorias.orEmpty().associate { it.id to it.nombre }
        val nombres = async(Dispatchers.IO) {
            try {
                origen.categorias(cual)
            } catch (_: ErrorProveedor) {
                conocidos
            }
        }
        val elementos = try {
            withContext(Dispatchers.IO) { origen.catalogo(cual) }
        } catch (e: ErrorProveedor) {
            nombres.cancel()
            // Con una copia guardada en pantalla, un fallo al renovarla no debe borrar la lista.
            if (guardado == null && !enPantalla) listas = listas + (cual to EstadoLista.Error(e.message.orEmpty()))
            return@coroutineScope false
        }
        if (guardado == null && !enPantalla) listas = listas + (cual to EstadoLista.Lista(elementos))
        val mapa = nombres.await()
        val lista = preparar(elementos, mapa)
        listas = listas + (cual to lista)
        withContext(Dispatchers.IO) { copia?.guardar(cual, elementos, mapa, System.currentTimeMillis()) }
        true
    }

    private suspend fun preparar(elementos: List<Elemento>, nombres: Map<String, String>) =
        withContext(Dispatchers.Default) {
            EstadoLista.Lista(elementos, agrupar(elementos, nombres), novedades(elementos, nombres))
        }

    /** Un canal se pone de inmediato; una película o serie abre primero su ficha. */
    fun abrir(elemento: Elemento) {
        when {
            elemento.tipo == Tipo.VIVO -> poner(listOf(elemento), 0)
            elemento.episodio -> abrirFicha(serieDe(elemento))
            else -> abrirFicha(elemento)
        }
    }

    /** La lista desde la que se abrió el canal: el control recorre esa misma (una categoría, los recientes, todos). */
    private var zapeo = emptyList<Elemento>()
    private var cambio: Job? = null

    private val canales get() = (listas[Tipo.VIVO] as? EstadoLista.Lista)?.elementos.orEmpty()

    fun verCanal(canal: Elemento, lista: List<Elemento>) {
        zapeo = lista
        poner(listOf(canal))
    }

    /** Pasa al canal de al lado, dando la vuelta al llegar al final. */
    fun cambiarCanal(pasos: Int) {
        val actual = viendo?.takeIf { it.tipo == Tipo.VIVO } ?: return
        val lista = zapeo.takeIf { it.size > 1 } ?: canales
        if (lista.isEmpty()) return
        val aqui = lista.indexOfFirst { it.clave == actual.clave }
        cambiarA(lista[if (aqui < 0) 0 else Math.floorMod(aqui + pasos, lista.size)])
    }

    /** Canal marcado con los números del control. Falso si no existe. */
    fun irACanal(numero: String): Boolean {
        if (viendo?.tipo != Tipo.VIVO) return false
        val canal = canales.firstOrNull { it.numero == numero.trimStart('0') } ?: return false
        zapeo = canales
        cambiarA(canal)
        return true
    }

    private fun cambiarA(canal: Elemento) {
        if (viendo?.clave == canal.clave) return
        viendo = canal
        cambio?.cancel()
        // El nombre cambia al instante, pero el video espera: al pasar varios canales de corrido no se abren todos.
        cambio = viewModelScope.launch {
            delay(350)
            if (viendo?.clave == canal.clave) poner(listOf(canal))
        }
    }

    private fun abrirFicha(elemento: Elemento) {
        detalle = elemento
        cargarFicha(elemento)
    }

    fun cerrarFicha() {
        detalle = null
    }

    fun cargarFicha(elemento: Elemento, forzar: Boolean = false) {
        val origen = proveedor ?: return
        val estado = fichas[elemento.clave]
        if (!forzar && (estado is EstadoFicha.Lista || estado == EstadoFicha.Cargando)) return
        viewModelScope.launch { pedirFicha(elemento, origen) }
    }

    private suspend fun pedirFicha(elemento: Elemento, origen: Proveedor): EstadoFicha {
        fichas = fichas + (elemento.clave to EstadoFicha.Cargando)
        val nuevo = try {
            EstadoFicha.Lista(withContext(Dispatchers.IO) { origen.detalle(elemento) })
        } catch (e: ErrorProveedor) {
            EstadoFicha.Error(e.message.orEmpty())
        }
        if (proveedor === origen) fichas = fichas + (elemento.clave to nuevo)
        return nuevo
    }

    /** La serie de un capítulo: la del catálogo si ya cargó, o lo que el propio capítulo recuerda. */
    private fun serieDe(capitulo: Elemento): Elemento =
        (listas[Tipo.SERIE] as? EstadoLista.Lista)?.elementos?.firstOrNull { it.id == capitulo.serieId }
            ?: Elemento(Tipo.SERIE, capitulo.serieId, capitulo.serie, "", "", imagen = capitulo.serieImagen)

    /** Pone la película. Sigue donde se quedó, salvo que se pida [desdeElPrincipio]. */
    fun verPelicula(pelicula: Elemento, desdeElPrincipio: Boolean = false): Unit =
        poner(listOf(pelicula), if (desdeElPrincipio) 0 else historial.posicion(pelicula))

    /** Pone un capítulo con los que siguen en fila: al terminar pasa solo al siguiente, también en la TV. */
    fun verCapitulo(capitulo: Elemento, desdeElPrincipio: Boolean = false) {
        val desde = if (desdeElPrincipio) 0 else historial.posicion(capitulo)
        val serie = serieDe(capitulo)
        val todos = (fichas[serie.clave] as? EstadoFicha.Lista)?.detalle?.capitulos.orEmpty()
        val inicio = todos.indexOfFirst { it.id == capitulo.id }
        if (inicio >= 0) {
            poner(todos.drop(inicio), desde)
            return
        }
        // Se retoma desde el inicio sin haber abierto la ficha: empieza ya y los que siguen se agregan al llegar.
        poner(listOf(capitulo), desde)
        val origen = proveedor ?: return
        viewModelScope.launch {
            val lista = (pedirFicha(serie, origen) as? EstadoFicha.Lista)?.detalle?.capitulos ?: return@launch
            val donde = lista.indexOfFirst { it.id == capitulo.id }
            if (donde >= 0 && reproduccion.actual?.clave == capitulo.clave) reproduccion.continuarCon(lista.drop(donde + 1))
        }
    }

    /** Desde «Seguir viendo»: continúa en el mismo punto. */
    fun retomar(avance: Avance): Unit =
        if (avance.elemento.episodio) verCapitulo(avance.elemento) else verPelicula(avance.elemento)

    fun quitarDeSeguirViendo(avance: Avance) = recordar(historial.quitar(avance))

    private fun recordar(nuevo: Historial) {
        if (nuevo === historial) return
        historial = nuevo
        val destino = archivo ?: return
        escritura.launch { destino.guardar(nuevo) }
    }

    private fun poner(lista: List<Elemento>, desde: Long = 0) {
        val origen = proveedor ?: return
        val r = reproductorDe(lista[0])
        r.reproducir(lista, 0, origen, cuenta?.formatoVivo ?: "ts", desde)
        r.enPantalla = true
        viendo = lista[0]
    }

    fun cerrarVideo() {
        val r = viendo?.let(::reproductorDe) ?: return
        viendo = null
        r.salirDePantalla()
    }

    /** Vuelve a la pantalla de lo que se está viendo en la TV. */
    fun volverAlVideo() {
        val actual = reproduccion.actual ?: return
        reproduccion.enPantalla = true
        viendo = actual
    }

    fun verTrailer(elemento: Elemento, video: String) {
        trailer = Trailer(sinAnio(elemento.nombre), video)
    }

    fun cerrarTrailer() {
        trailer = null
    }

    override fun onCleared() {
        reproduccion.liberar()
        enVivo.liberar()
    }

    fun cerrarAviso() {
        aviso = null
    }

    fun salir() {
        cerrarEntrarEnTele()
        precarga?.cancel()
        reproduccion.detener()
        enVivo.liberar()
        fichas = emptyMap()
        detalle = null
        trailer = null
        seccion = Seccion.INICIO
        // El historial se queda guardado en el celular: solo lo vuelve a ver quien entre con esta misma cuenta.
        historial = Historial()
        archivo = null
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
        renovacion = null
        listas = emptyMap()
        pantalla = Pantalla.Entrar()
    }

    private companion object {
        const val VIGENCIA_MS = 6 * 60 * 60 * 1000L
    }
}
