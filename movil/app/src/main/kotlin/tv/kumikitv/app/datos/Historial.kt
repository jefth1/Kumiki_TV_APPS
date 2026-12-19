package tv.kumikitv.app.datos

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/** Hasta dónde va una película o un capítulo. Los tiempos van en milisegundos. */
data class Avance(
    val elemento: Elemento,
    val posicion: Long,
    /** 0 si todavía no se sabe cuánto dura. */
    val duracion: Long,
    val fecha: Long,
    val visto: Boolean = false,
    /** El cliente lo quitó de «Seguir viendo»; vuelve solo si lo pone otra vez. */
    val oculto: Boolean = false,
) {
    /** De 0 a 1, para la barra de avance. */
    val fraccion: Float get() = when {
        visto -> 1f
        duracion <= 0 -> 0f
        else -> (posicion.toFloat() / duracion).coerceIn(0f, 1f)
    }
    val minutosRestantes: Int get() = if (duracion <= 0) 0 else ((duracion - posicion).coerceAtLeast(0) / 60_000).toInt()

    /** Una película es su propio grupo; los capítulos se juntan por serie. */
    val grupo: String get() = grupoDe(elemento)
}

private fun grupoDe(e: Elemento) = if (e.episodio) "serie:${e.serieId.ifEmpty { e.serie }}" else e.clave

/**
 * Lo que esta cuenta ha visto en este celular. Es inmutable: cada cambio da un historial nuevo,
 * así la pantalla se actualiza sola y guardarlo en otro hilo es seguro.
 */
class Historial(
    val avances: Map<String, Avance> = emptyMap(),
    /** Últimos canales vistos, del más reciente al más antiguo. */
    val canales: List<Elemento> = emptyList(),
) {
    /** Una entrada por película o serie (la más reciente), sin lo que ya se terminó. */
    val seguirViendo: List<Avance> by lazy {
        avances.values.groupBy { it.grupo }.values
            .map { grupo -> grupo.maxBy { it.fecha } }
            .filter { !it.visto && !it.oculto }
            .sortedByDescending { it.fecha }
    }

    fun de(e: Elemento): Avance? = avances[e.clave]

    /** Dónde empezar: 0 si es nuevo o si ya se había terminado. */
    fun posicion(e: Elemento): Long = de(e)?.takeIf { !it.visto }?.posicion ?: 0

    /** El capítulo que toca de una serie, o null si no se ha empezado (o ya se terminó). */
    fun siguienteDe(serie: Elemento): Avance? =
        avances.values.filter { it.grupo == "serie:${serie.id}" }.maxByOrNull { it.fecha }?.takeIf { !it.visto }

    /** Cerca del final (créditos) cuenta como visto, y si es un capítulo pasa a tocar el [siguiente]. */
    fun anotar(e: Elemento, posicion: Long, duracion: Long, siguiente: Elemento?, ahora: Long): Historial {
        if (e.tipo == Tipo.VIVO || posicion < MINIMO_MS) return this
        val visto = duracion > 0 && posicion >= duracion * FINAL
        val nuevos = avances.toMutableMap()
        nuevos[e.clave] = Avance(ligero(e), posicion, maxOf(duracion, 0), ahora, visto)
        if (visto && siguiente != null) {
            val previo = nuevos[siguiente.clave]
            nuevos[siguiente.clave] =
                if (previo == null || previo.visto) Avance(ligero(siguiente), 0, 0, ahora + 1)
                else previo.copy(fecha = ahora + 1, oculto = false)
        }
        return Historial(recortar(nuevos), canales)
    }

    fun anotarCanal(canal: Elemento): Historial =
        if (canales.firstOrNull()?.id == canal.id) this
        else Historial(avances, (listOf(ligero(canal)) + canales.filter { it.id != canal.id }).take(MAX_CANALES))

    /** Quita de «Seguir viendo» una película o serie. Lo visto y el avance se conservan en su ficha. */
    fun quitar(avance: Avance): Historial =
        Historial(avances.mapValues { (_, a) -> if (a.grupo == avance.grupo) a.copy(oculto = true) else a }, canales)

    private fun recortar(todos: Map<String, Avance>) =
        if (todos.size <= MAX_AVANCES) todos
        else todos.values.sortedByDescending { it.fecha }.take(MAX_AVANCES).associateBy { it.elemento.clave }

    private fun ligero(e: Elemento) = e.copy(sinopsis = "", categorias = emptySet())

    companion object {
        /** Menos que esto es haber abierto algo por curiosidad. */
        const val MINIMO_MS = 15_000L
        const val FINAL = 0.93
        private const val MAX_AVANCES = 600
        private const val MAX_CANALES = 12
    }
}

/** El historial en el celular, separado por cuenta. Sin credenciales ni direcciones de video. */
class ArchivoHistorial(carpeta: File, credenciales: Credenciales) {
    private val archivo = File(carpeta, "historial-${credenciales.huella}.json")

    fun leer(): Historial = try {
        val raiz = Json.parseToJsonElement(archivo.readText()).jsonObject
        val avances = raiz["avances"]!!.jsonArray.mapNotNull { fila ->
            val o = fila.jsonObject
            val e = elemento(o["e"]!!.jsonObject) ?: return@mapNotNull null
            Avance(e, o.numero("posicion"), o.numero("duracion"), o.numero("fecha"), o.numero("visto") == 1L, o.numero("oculto") == 1L)
        }
        Historial(
            avances.associateBy { it.elemento.clave },
            raiz["canales"]!!.jsonArray.mapNotNull { elemento(it.jsonObject) },
        )
    } catch (_: Exception) {
        Historial()
    }

    fun guardar(h: Historial) {
        val raiz = JsonObject(mapOf(
            "avances" to JsonArray(h.avances.values.map { a ->
                JsonObject(mapOf(
                    "e" to json(a.elemento), "posicion" to JsonPrimitive(a.posicion),
                    "duracion" to JsonPrimitive(a.duracion), "fecha" to JsonPrimitive(a.fecha),
                    "visto" to JsonPrimitive(if (a.visto) 1 else 0), "oculto" to JsonPrimitive(if (a.oculto) 1 else 0),
                ))
            }),
            "canales" to JsonArray(h.canales.map(::json)),
        ))
        // Se escribe aparte y se cambia de nombre: si el celular se apaga a medias, lo anterior sigue sano.
        val temporal = File(archivo.path + ".tmp")
        try {
            temporal.writeText(raiz.toString())
            if (!temporal.renameTo(archivo)) temporal.delete()
        } catch (_: Exception) {
            temporal.delete()
        }
    }

    private fun json(e: Elemento) = JsonObject(buildMap {
        put("tipo", JsonPrimitive(e.tipo.ruta))
        put("id", JsonPrimitive(e.id))
        put("nombre", JsonPrimitive(e.nombre))
        put("extension", JsonPrimitive(e.extension))
        fun poner(campo: String, valor: String) { if (valor.isNotEmpty()) put(campo, JsonPrimitive(valor)) }
        poner("numero", e.numero)
        poner("imagen", e.imagen)
        poner("genero", e.genero)
        poner("estreno", e.estreno)
        e.calificacion?.let { put("calificacion", JsonPrimitive(it)) }
        if (e.episodio) {
            put("episodio", JsonPrimitive(1))
            put("temporada", JsonPrimitive(e.temporada))
            put("capitulo", JsonPrimitive(e.capitulo))
            poner("serie", e.serie)
            poner("serieId", e.serieId)
            poner("serieImagen", e.serieImagen)
            poner("dura", e.duracion)
        }
    })

    private fun elemento(o: JsonObject): Elemento? {
        val tipo = Tipo.entries.firstOrNull { it.ruta == o.texto("tipo") } ?: return null
        val id = o.texto("id").ifEmpty { return null }
        return Elemento(
            tipo, id, o.texto("nombre"), o.texto("numero"), o.texto("extension"), o.texto("imagen"),
            genero = o.texto("genero"), estreno = o.texto("estreno"), calificacion = o.texto("calificacion").toFloatOrNull(),
            episodio = o.numero("episodio") == 1L, serie = o.texto("serie"), temporada = o.numero("temporada").toInt(),
            capitulo = o.numero("capitulo").toInt(), duracion = o.texto("dura"), serieId = o.texto("serieId"),
            serieImagen = o.texto("serieImagen"),
        )
    }

    private fun JsonObject.texto(campo: String) = this[campo]?.jsonPrimitive?.contentOrNull.orEmpty()
    private fun JsonObject.numero(campo: String) = texto(campo).toLongOrNull() ?: 0
}
