package tv.kumikitv.app.datos

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.decodeToSequence
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.BufferedInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.TimeZone

/** Error con un mensaje que se puede mostrar tal cual al cliente. */
open class ErrorProveedor(mensaje: String) : Exception(mensaje)

/** El proveedor contestó que esta cuenta no entra: no sirve reintentar con los mismos datos. */
class AccesoRechazado(mensaje: String) : ErrorProveedor(mensaje)

// No es data class a propósito: así un toString() nunca muestra la contraseña.
class Credenciales(val servidor: String, val usuario: String, val clave: String) {
    val sinCifrar get() = servidor.startsWith("http://")

    /** Para separar lo guardado de cada cuenta sin escribir su servidor ni su usuario. */
    val huella: String by lazy {
        MessageDigest.getInstance("SHA-256").digest("$servidor\n$usuario".toByteArray())
            .joinToString("") { "%02x".format(it) }.take(16)
    }

    companion object {
        /**
         * Acepta la dirección del servidor (sin esquema se asume https) o un enlace
         * M3U/get.php completo, del que salen también el usuario y la contraseña.
         */
        fun desde(servidor: String, usuario: String, clave: String): Credenciales {
            val texto = servidor.trim()
            if (texto.isEmpty()) throw ErrorProveedor("Escribe la dirección del servidor.")
            val completo = if ("://" in texto) texto else "https://$texto"
            val uri = try {
                URI(completo)
            } catch (_: Exception) {
                throw ErrorProveedor("La dirección del servidor no es válida.")
            }
            val esquema = uri.scheme?.lowercase()
            if (esquema !in setOf("http", "https") || uri.host.isNullOrEmpty() || uri.rawUserInfo != null) {
                throw ErrorProveedor("La dirección del servidor no es válida.")
            }
            val parametros = parametros(uri.rawQuery)
            val usuarioFinal = usuario.trim().ifEmpty { parametros["username"].orEmpty() }
            val claveFinal = clave.ifEmpty { parametros["password"].orEmpty() }
            if (usuarioFinal.isEmpty() || claveFinal.isEmpty()) {
                throw ErrorProveedor("Escribe tu usuario y tu contraseña.")
            }
            val puerto = if (uri.port > 0) ":${uri.port}" else ""
            val ruta = uri.rawPath.orEmpty()
                .replace(Regex("/(get|player_api|xmltv)\\.php$"), "")
                .trimEnd('/')
            return Credenciales("$esquema://${uri.host}$puerto$ruta", usuarioFinal, claveFinal)
        }

        private fun parametros(query: String?): Map<String, String> =
            query.orEmpty().split("&").mapNotNull { par ->
                val corte = par.indexOf('=')
                if (corte <= 0) return@mapNotNull null
                try {
                    par.take(corte) to URLDecoder.decode(par.drop(corte + 1), "UTF-8")
                } catch (_: IllegalArgumentException) {
                    null
                }
            }.toMap()
    }
}

enum class Tipo(val ruta: String, val accion: String, val accionCategorias: String) {
    VIVO("live", "get_live_streams", "get_live_categories"),
    PELICULA("movie", "get_vod_streams", "get_vod_categories"),
    SERIE("series", "get_series", "get_series_categories"),
}

data class Elemento(
    val tipo: Tipo,
    val id: String,
    val nombre: String,
    val numero: String,
    val extension: String,
    val imagen: String = "",
    val sinopsis: String = "",
    val genero: String = "",
    val estreno: String = "",
    val categorias: Set<String> = emptySet(),
    /** Solo en capítulos: el id es el del capítulo y la serie va aparte. */
    val episodio: Boolean = false,
    val serie: String = "",
    val temporada: Int = 0,
    val capitulo: Int = 0,
    val duracion: String = "",
    /** Solo en capítulos: para volver a la ficha de su serie. */
    val serieId: String = "",
    val serieImagen: String = "",
    /** De 0 a 10; null si el proveedor no la manda. */
    val calificacion: Float? = null,
    /** Segundos desde 1970 en que el proveedor lo agregó; 0 si no lo dice. */
    val agregado: Long = 0,
    val adultos: Boolean = false,
) {
    val paraBuscar: String = normalizar(nombre)

    /** Distingue entre canal, película, serie y capítulo aunque compartan número. */
    val clave: String get() = "${tipo.ruta}:${if (episodio) "e" else ""}$id"

    /** «Serie · T1 E3» en capítulos; el nombre tal cual en lo demás. */
    val tituloCompleto: String
        get() = if (episodio) "$serie · T$temporada E$capitulo" else nombre
}

data class Temporada(val numero: Int, val nombre: String, val capitulos: List<Elemento>)

/** Lo que se sabe de una película o serie para decidir si verla. Lo que falte queda vacío. */
data class Ficha(
    val sinopsis: String = "",
    val genero: String = "",
    /** Año de estreno. */
    val estreno: String = "",
    val duracion: String = "",
    /** De 0 a 10. */
    val calificacion: Float? = null,
    val reparto: String = "",
    val direccion: String = "",
    val pais: String = "",
    /** Edad recomendada tal como la manda el proveedor: «PG-13», «16+»… */
    val clasificacion: String = "",
    val imagen: String = "",
    /** Imagen horizontal de fondo. */
    val fondo: String = "",
    /** Identificador del video en YouTube. */
    val trailer: String = "",
) {
    /** Completa lo que no vino en la ficha con lo que ya se sabía por el catálogo. */
    fun con(e: Elemento) = copy(
        sinopsis = sinopsis.ifEmpty { e.sinopsis }, genero = genero.ifEmpty { e.genero },
        estreno = estreno.ifEmpty { e.estreno }, calificacion = calificacion ?: e.calificacion,
        imagen = imagen.ifEmpty { e.imagen },
    )
}

/** Una serie completa: su ficha y sus capítulos. Una película no tiene temporadas. */
data class Detalle(val ficha: Ficha, val temporadas: List<Temporada> = emptyList()) {
    val capitulos get() = temporadas.flatMap { it.capitulos }
}

data class Cuenta(
    val formatos: List<String>,
    val usuario: String = "",
    /** Estado tal como lo manda el proveedor: Active, Expired, Trial… */
    val estado: String = "",
    /** Segundos desde 1970; null si el proveedor no indica vencimiento. */
    val vence: Long? = null,
    val creada: Long? = null,
    val conexionesMax: Int? = null,
    val conexionesActivas: Int? = null,
    val prueba: Boolean = false,
) {
    val formatoVivo get() = if ("m3u8" in formatos) "m3u8" else "ts"

    val estadoLegible get() = when (estado.lowercase()) {
        "active", "" -> if (prueba) "De prueba" else "Activa"
        "expired" -> "Vencida"
        "trial" -> "De prueba"
        "disabled" -> "Desactivada"
        "banned" -> "Bloqueada"
        else -> estado
    }

    /** Días de calendario que faltan para el vencimiento (0 = vence hoy, negativo = ya venció). */
    fun diasRestantes(ahoraMs: Long = System.currentTimeMillis(), zona: TimeZone = TimeZone.getDefault()): Int? =
        vence?.let { diaLocal(it * 1000, zona) - diaLocal(ahoraMs, zona) }

    fun plazo(ahoraMs: Long = System.currentTimeMillis(), zona: TimeZone = TimeZone.getDefault()): String {
        val dias = diasRestantes(ahoraMs, zona) ?: return "Sin fecha de vencimiento"
        return when {
            vence!! * 1000 <= ahoraMs -> "Ya venció"
            dias <= 0 -> "Vence hoy"
            dias == 1 -> "Queda 1 día"
            else -> "Quedan $dias días"
        }
    }

    private fun diaLocal(ms: Long, zona: TimeZone) = Math.floorDiv(ms + zona.getOffset(ms), 86_400_000L).toInt()
}

/** Cliente de la API Xtream Codes. Todas las llamadas bloquean: usar fuera del hilo principal. */
class Proveedor(val credenciales: Credenciales) {

    fun cuenta(): Cuenta {
        val info = (pedir() as? JsonObject)?.get("user_info") as? JsonObject
        if (info?.texto("auth") != "1") {
            throw AccesoRechazado("El usuario o la contraseña no son correctos.")
        }
        when (info.texto("status").lowercase()) {
            "expired" -> throw AccesoRechazado("Tu cuenta ya venció. Renuévala para seguir viendo.")
            "banned", "disabled" -> throw AccesoRechazado("Tu cuenta está desactivada.")
        }
        val formatos = (info["allowed_output_formats"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        return Cuenta(
            formatos,
            usuario = info.texto("username"),
            estado = info.texto("status"),
            vence = info.texto("exp_date").toLongOrNull()?.takeIf { it > 0 },
            creada = info.texto("created_at").toLongOrNull()?.takeIf { it > 0 },
            conexionesMax = info.texto("max_connections").toIntOrNull(),
            conexionesActivas = info.texto("active_cons").toIntOrNull(),
            prueba = info.texto("is_trial") == "1",
        )
    }

    fun categorias(tipo: Tipo): Map<String, String> {
        val filas = pedir(tipo.accionCategorias) as? JsonArray ?: return emptyMap()
        return buildMap {
            for (fila in filas) {
                if (fila !is JsonObject) continue
                val id = fila.texto("category_id")
                val nombre = fila.texto("category_name")
                if (id.isNotEmpty() && nombre.isNotEmpty()) put(id, nombre)
            }
        }
    }

    /** Se lee fila por fila mientras llega, sin cargar en memoria la respuesta entera. */
    @OptIn(ExperimentalSerializationApi::class)
    fun catalogo(tipo: Tipo): List<Elemento> = pedirDatos(tipo.accion) { entrada ->
        entrada.mark(1)
        var primero = entrada.read()
        while (primero != -1 && primero.toChar().isWhitespace()) {
            entrada.mark(1)
            primero = entrada.read()
        }
        if (primero != '['.code) throw ErrorProveedor("El proveedor no entregó la lista completa.")
        entrada.reset()
        Json.decodeToSequence(entrada, JsonElement.serializer(), DecodeSequenceMode.ARRAY_WRAPPED)
            .let { convertir(tipo, it) }
    }

    private fun convertir(tipo: Tipo, filas: Sequence<JsonElement>): List<Elemento> {
        return filas.mapNotNull { fila ->
            if (fila !is JsonObject) return@mapNotNull null
            val nombre = fila.texto("name")
            val id = fila.texto(if (tipo == Tipo.SERIE) "series_id" else "stream_id")
            if (nombre.isEmpty() || !esNumero(id)) return@mapNotNull null
            val portada = fila.texto("stream_icon").ifEmpty { fila.texto("cover") }
            Elemento(
                tipo, id, nombre, fila.texto("num"),
                fila.texto("container_extension").takeIf(FORMATO::matches) ?: "mp4",
                imagen = portada.takeIf {
                    it.length <= 4096 && (it.startsWith("https://") || it.startsWith("http://"))
                }.orEmpty(),
                sinopsis = if (tipo == Tipo.SERIE) fila.texto("plot") else "",
                genero = if (tipo == Tipo.SERIE) fila.texto("genre") else "",
                categorias = buildSet {
                    fila.texto("category_id").takeIf { it.isNotEmpty() }?.let { add(it) }
                    (fila["category_ids"] as? JsonArray)?.forEach { valor ->
                        (valor as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
                    }
                },
                estreno = if (tipo == Tipo.SERIE) fila.anio() else "",
                calificacion = if (tipo == Tipo.VIVO) null else fila.calificacion(),
                agregado = if (tipo == Tipo.VIVO) 0 else
                    fila.texto(if (tipo == Tipo.SERIE) "last_modified" else "added").toLongOrNull() ?: 0,
                adultos = fila.texto("is_adult") == "1",
            )
        }.distinctBy { it.id }.toList()
    }

    /** Descripción, calificación, reparto y tráiler; en series, también temporadas y capítulos en orden. */
    fun detalle(elemento: Elemento): Detalle = when {
        elemento.episodio || !esNumero(elemento.id) -> Detalle(Ficha())
        elemento.tipo == Tipo.PELICULA -> {
            val raiz = pedir("get_vod_info&vod_id=${elemento.id}") as? JsonObject
                ?: throw ErrorProveedor("El proveedor no entregó los datos de esta película.")
            // Sin datos, muchos proveedores mandan «info» como lista vacía.
            Detalle(ficha(raiz["info"] as? JsonObject).con(elemento))
        }
        elemento.tipo == Tipo.SERIE -> detalleSerie(elemento)
        else -> Detalle(Ficha())
    }

    private fun ficha(info: JsonObject?): Ficha {
        if (info == null) return Ficha()
        fun primero(vararg campos: String) =
            campos.firstNotNullOfOrNull { c -> info.texto(c).takeIf { it.isNotEmpty() && it.lowercase() !in VACIOS } }.orEmpty()
        return Ficha(
            sinopsis = primero("plot", "description"),
            genero = primero("genre"),
            estreno = info.anio(),
            duracion = duracionLegible(info),
            calificacion = info.calificacion(),
            reparto = sinRepetir(primero("cast", "actors")),
            direccion = sinRepetir(primero("director")),
            pais = primero("country"),
            clasificacion = primero("mpaa_rating", "age"),
            imagen = direccionWeb(primero("cover_big", "movie_image", "cover")),
            fondo = direccionWeb((info["backdrop_path"] as? JsonArray)?.firstNotNullOfOrNull { (it as? JsonPrimitive)?.contentOrNull }
                ?: info.texto("backdrop_path")),
            trailer = idYoutube(info.texto("youtube_trailer")),
        )
    }

    private fun detalleSerie(serie: Elemento): Detalle {
        val raiz = pedir("get_series_info&series_id=${serie.id}") as? JsonObject
            ?: throw ErrorProveedor("El proveedor no entregó los capítulos de esta serie.")
        return Detalle(ficha(raiz["info"] as? JsonObject).con(serie), temporadas(raiz, serie))
    }

    private fun temporadas(raiz: JsonObject, serie: Elemento): List<Temporada> {
        val nombres = (raiz["seasons"] as? JsonArray).orEmpty().mapNotNull { t ->
            (t as? JsonObject)?.let { o -> o.texto("season_number").toIntOrNull()?.let { it to o.texto("name") } }
        }.toMap()
        // Unos proveedores agrupan por temporada {"1":[…]} y otros mandan una lista de listas.
        val grupos: List<Pair<String, JsonArray>> = when (val e = raiz["episodes"]) {
            is JsonObject -> e.entries.mapNotNull { (k, v) -> (v as? JsonArray)?.let { k to it } }
            is JsonArray -> e.mapIndexedNotNull { i, v -> (v as? JsonArray)?.let { (i + 1).toString() to it } }
            else -> emptyList()
        }
        // Cada capítulo una vez y cada temporada una vez, aunque el proveedor los mande repetidos o mal agrupados.
        val capitulos = grupos.flatMap { (clave, lista) ->
            lista.mapNotNull { fila ->
                val o = fila as? JsonObject ?: return@mapNotNull null
                val id = o.texto("id")
                if (!esNumero(id)) return@mapNotNull null
                val info = o["info"] as? JsonObject
                val numero = o.texto("episode_num").toIntOrNull() ?: 0
                val temporada = o.texto("season").toIntOrNull() ?: clave.toIntOrNull() ?: 0
                Elemento(
                    Tipo.SERIE, id, limpiarCapitulo(o.texto("title"), serie.nombre, numero), "",
                    o.texto("container_extension").takeIf(FORMATO::matches) ?: "mp4",
                    imagen = info?.texto("movie_image")?.takeIf { it.startsWith("http") }.orEmpty().ifEmpty { serie.imagen },
                    sinopsis = info?.texto("plot").orEmpty(),
                    episodio = true, serie = sinAnio(serie.nombre), temporada = temporada, capitulo = numero,
                    duracion = info?.let { duracionLegible(it) }.orEmpty(),
                    serieId = serie.id, serieImagen = serie.imagen,
                )
            }
        }.distinctBy { it.id }
        return capitulos.groupBy { it.temporada }.map { (numero, lista) ->
            Temporada(numero, nombres[numero]?.takeIf { it.isNotBlank() } ?: "Temporada $numero", lista.sortedBy { it.capitulo })
        }.sortedBy { it.numero }
    }

    /** La dirección lleva usuario y contraseña: nunca mostrarla ni escribirla en registros. */
    fun direccion(elemento: Elemento, extension: String): String {
        if ((elemento.tipo == Tipo.SERIE && !elemento.episodio) || !esNumero(elemento.id) || !FORMATO.matches(extension)) {
            throw ErrorProveedor("El proveedor no indicó un formato que se pueda reproducir.")
        }
        val c = credenciales
        return "${c.servidor}/${elemento.tipo.ruta}/${codificar(c.usuario)}/${codificar(c.clave)}/${elemento.id}.$extension"
    }

    private fun pedir(accion: String? = null): JsonElement = pedirDatos(accion) { entrada ->
        Json.parseToJsonElement(entrada.bufferedReader().readText())
    }

    private fun <T> pedirDatos(accion: String?, leer: (BufferedInputStream) -> T): T {
        val c = credenciales
        val url = "${c.servidor}/player_api.php?username=${codificar(c.usuario)}&password=${codificar(c.clave)}" +
            if (accion != null) "&action=$accion" else ""
        repeat(2) { intento ->
            try {
                return descargar(URL(url), leer)
            } catch (_: IOException) {
                if (intento == 0) Thread.sleep(500)
            }
        }
        throw ErrorProveedor("No se pudo contactar con el servidor. Revisa tu internet y la dirección.")
    }

    private fun <T> descargar(url: URL, leer: (BufferedInputStream) -> T): T {
        val conexion = url.openConnection() as HttpURLConnection
        try {
            conexion.connectTimeout = 8_000
            conexion.readTimeout = 40_000
            conexion.instanceFollowRedirects = false
            conexion.setRequestProperty("User-Agent", AGENTE)
            when (val codigo = conexion.responseCode) {
                200 -> Unit
                401, 403 -> throw AccesoRechazado("Acceso rechazado. Revisa tu usuario y contraseña.")
                else -> throw ErrorProveedor("El servidor respondió con el código $codigo.")
            }
            return BufferedInputStream(conexion.inputStream, 64 * 1024).use { entrada ->
                try {
                    leer(entrada)
                } catch (_: SerializationException) {
                    throw ErrorProveedor("El proveedor envió una respuesta que no se entiende.")
                } catch (_: IllegalArgumentException) {
                    throw ErrorProveedor("El proveedor envió una respuesta que no se entiende.")
                }
            }
        } finally {
            conexion.disconnect()
        }
    }

    companion object {
        const val AGENTE = "kumikiTV/1.0"
        private val FORMATO = Regex("[a-zA-Z0-9]{1,8}")

        private val VACIOS = setOf("null", "n/a", "none", "0")

        private fun esNumero(id: String) = id.isNotEmpty() && id.all { it in '0'..'9' }

        /** «Ana, Ana, Leo» → «Ana, Leo». */
        private fun sinRepetir(nombres: String) =
            nombres.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(", ")

        private fun direccionWeb(texto: String) =
            texto.takeIf { it.length <= 4096 && (it.startsWith("https://") || it.startsWith("http://")) }.orEmpty()

        internal fun codificar(texto: String): String =
            URLEncoder.encode(texto, "UTF-8").replace("+", "%20").replace("*", "%2A").replace("%7E", "~")
    }
}

/** «Mi serie - S01E03 - El regreso» → «El regreso»; si no queda nada útil, «Capítulo 3». */
internal fun limpiarCapitulo(titulo: String, serie: String, numero: Int): String {
    var texto = titulo.trim()
    val nombre = sinAnio(serie)
    if (nombre.isNotBlank() && normalizar(texto).startsWith(normalizar(nombre))) {
        texto = texto.drop(nombre.length).trimStart(' ', '-', '–', '—', ':', '|', '.')
    }
    // Todo lo que va hasta la marca «S01E03», «T1 E3» o «1x03», incluida.
    MARCA_CAPITULO.find(texto)?.let { texto = texto.substring(it.range.last + 1) }
    texto = texto.trim().trimStart('-', '–', '—', ':', '|', '.').trim()
    return texto.ifEmpty { "Capítulo $numero" }
}

private val MARCA_CAPITULO = Regex("(?i)(?:^|.*?[\\s\\-–—|:.(\\[])(?:S\\d{1,2}\\s*E\\d{1,3}|T\\d{1,2}\\s*E\\d{1,3}|\\d{1,2}x\\d{1,3})(?=$|[\\s\\-–—|:.)\\]])")

/** «Silo (2023)» → «Silo». */
internal fun sinAnio(nombre: String) = nombre.replace(Regex("\\s*\\((?:19|20)\\d{2}\\)\\s*$"), "").trim().ifEmpty { nombre }

private fun duracionLegible(info: JsonObject): String {
    val segundos = info.texto("duration_secs").toIntOrNull()?.takeIf { it > 0 }
        ?: info.texto("duration").split(":").mapNotNull { it.toIntOrNull() }
            .takeIf { it.size == 3 }?.let { (h, m, s) -> h * 3600 + m * 60 + s }
        ?: info.texto("episode_run_time").toIntOrNull()?.takeIf { it in 1..600 }?.let { it * 60 }
        ?: return ""
    val minutos = (segundos + 30) / 60
    return when {
        minutos <= 0 -> ""
        minutos < 60 -> "$minutos min"
        minutos % 60 == 0 -> "${minutos / 60} h"
        else -> "${minutos / 60} h ${minutos % 60} min"
    }
}

private val ID_YOUTUBE = Regex("[A-Za-z0-9_-]{11}")
private val ENLACE_YOUTUBE = Regex("(?:v=|youtu\\.be/|/embed/|/shorts/|/v/)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])")

/** El proveedor puede mandar solo el identificador o el enlace completo. */
internal fun idYoutube(texto: String): String =
    texto.trim().let { if (ID_YOUTUBE.matches(it)) it else ENLACE_YOUTUBE.find(it)?.groupValues?.get(1).orEmpty() }

private val ANIO = Regex("(?:19|20)\\d{2}")

/** El año de estreno; según el proveedor el campo se llama distinto y la fecha viene en otro orden. */
private fun JsonObject.anio(): String =
    listOf("releaseDate", "release_date", "releasedate", "year").firstNotNullOfOrNull { ANIO.find(texto(it))?.value }.orEmpty()

/** Siempre de 0 a 10. Un cero significa «sin calificar», no «pésima». */
private fun JsonObject.calificacion(): Float? {
    fun numero(campo: String) = texto(campo).replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() && it > 0f }
    val directa = numero("rating")?.let { if (it > 10f) it / 10f else it }?.takeIf { it <= 10f }
    return directa ?: numero("rating_5based")?.takeIf { it <= 5f }?.let { it * 2 }
}

/** Los proveedores mezclan números y textos en el mismo campo. */
private fun JsonObject.texto(campo: String): String =
    (this[campo] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
