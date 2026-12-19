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
import java.util.TimeZone

/** Error con un mensaje que se puede mostrar tal cual al cliente. */
open class ErrorProveedor(mensaje: String) : Exception(mensaje)

/** El proveedor contestó que esta cuenta no entra: no sirve reintentar con los mismos datos. */
class AccesoRechazado(mensaje: String) : ErrorProveedor(mensaje)

// No es data class a propósito: así un toString() nunca muestra la contraseña.
class Credenciales(val servidor: String, val usuario: String, val clave: String) {
    val sinCifrar get() = servidor.startsWith("http://")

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
) {
    val paraBuscar: String = normalizar(nombre)

    /** «Serie · T1 E3» en capítulos; el nombre tal cual en lo demás. */
    val tituloCompleto: String
        get() = if (episodio) "$serie · T$temporada E$capitulo" else nombre
}

data class Temporada(val numero: Int, val nombre: String, val capitulos: List<Elemento>)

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
                estreno = if (tipo == Tipo.SERIE) fila.texto("releaseDate").take(4).takeIf(::esNumero).orEmpty() else "",
            )
        }.distinctBy { it.id }.toList()
    }

    /** Temporadas y capítulos de una serie, en orden. */
    fun temporadas(serie: Elemento): List<Temporada> {
        if (serie.tipo != Tipo.SERIE || serie.episodio || !esNumero(serie.id)) return emptyList()
        val raiz = pedir("get_series_info&series_id=${serie.id}") as? JsonObject
            ?: throw ErrorProveedor("El proveedor no entregó los capítulos de esta serie.")
        val nombres = (raiz["seasons"] as? JsonArray).orEmpty().mapNotNull { t ->
            (t as? JsonObject)?.let { o -> o.texto("season_number").toIntOrNull()?.let { it to o.texto("name") } }
        }.toMap()
        // Unos proveedores agrupan por temporada {"1":[…]} y otros mandan una lista de listas.
        val grupos: List<Pair<String, JsonArray>> = when (val e = raiz["episodes"]) {
            is JsonObject -> e.entries.mapNotNull { (k, v) -> (v as? JsonArray)?.let { k to it } }
            is JsonArray -> e.mapIndexedNotNull { i, v -> (v as? JsonArray)?.let { (i + 1).toString() to it } }
            else -> emptyList()
        }
        return grupos.mapNotNull { (clave, lista) ->
            val capitulos = lista.mapNotNull { fila ->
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
                )
            }.sortedBy { it.capitulo }
            val numero = capitulos.firstOrNull()?.temporada ?: clave.toIntOrNull() ?: 0
            if (capitulos.isEmpty()) null
            else Temporada(numero, nombres[numero]?.takeIf { it.isNotBlank() } ?: "Temporada $numero", capitulos)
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

        private fun esNumero(id: String) = id.isNotEmpty() && id.all { it in '0'..'9' }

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
    val segundos = info.texto("duration_secs").toIntOrNull()
        ?: info.texto("duration").split(":").mapNotNull { it.toIntOrNull() }
            .takeIf { it.size == 3 }?.let { (h, m, s) -> h * 3600 + m * 60 + s }
        ?: return ""
    val minutos = (segundos + 30) / 60
    return when {
        minutos <= 0 -> ""
        minutos < 60 -> "$minutos min"
        minutos % 60 == 0 -> "${minutos / 60} h"
        else -> "${minutos / 60} h ${minutos % 60} min"
    }
}

/** Los proveedores mezclan números y textos en el mismo campo. */
private fun JsonObject.texto(campo: String): String =
    (this[campo] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
