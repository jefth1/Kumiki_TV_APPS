package tv.kumikitv.app.datos

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File

class Guardado(val elementos: List<Elemento>, val nombres: Map<String, String>, val fecha: Long)

/**
 * Copia del catálogo en el celular, para abrir al instante y no pedir 12 mil títulos cada vez.
 * Solo guarda nombres e imágenes: nunca credenciales ni direcciones de video.
 */
class CacheCatalogo(private val carpeta: File, credenciales: Credenciales) {
    private val cuenta = credenciales.huella

    private fun archivo(tipo: Tipo) = File(carpeta, "$PREFIJO$cuenta-${tipo.ruta}.json")

    fun leer(tipo: Tipo): Guardado? = try {
        val raiz = Json.parseToJsonElement(archivo(tipo).readText()).jsonObject
        if (raiz["v"]?.jsonPrimitive?.longOrNull != VERSION) {
            null
        } else {
            val nombres = raiz["nombres"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content }
            val elementos = raiz["elementos"]!!.jsonArray.map { fila ->
                val c = fila.jsonArray
                fun t(i: Int) = c[i].jsonPrimitive.content
                Elemento(
                    tipo, t(0), t(1), t(2), t(3), imagen = t(4), sinopsis = t(5), genero = t(6), estreno = t(7),
                    categorias = c[8].jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull }.toSet(),
                    calificacion = t(9).toFloatOrNull(), agregado = t(10).toLongOrNull() ?: 0, adultos = t(11) == "1",
                )
            }
            Guardado(elementos, nombres, raiz["fecha"]!!.jsonPrimitive.longOrNull ?: 0)
        }
    } catch (_: Exception) {
        null
    }

    fun guardar(tipo: Tipo, elementos: List<Elemento>, nombres: Map<String, String>, fecha: Long) {
        val filas = JsonArray(elementos.map { e ->
            JsonArray(
                listOf(e.id, e.nombre, e.numero, e.extension, e.imagen, e.sinopsis, e.genero, e.estreno)
                    .map(::JsonPrimitive)
                    .plusElement(JsonArray(e.categorias.map(::JsonPrimitive)))
                    .plus(listOf(e.calificacion?.toString().orEmpty(), e.agregado.toString(), if (e.adultos) "1" else "")
                        .map(::JsonPrimitive)),
            )
        })
        val raiz = JsonObject(mapOf(
            "v" to JsonPrimitive(VERSION),
            "fecha" to JsonPrimitive(fecha),
            "nombres" to JsonObject(nombres.mapValues { JsonPrimitive(it.value) }),
            "elementos" to filas,
        ))
        // Se escribe aparte y se cambia de nombre: si el celular se apaga a medias, la copia anterior sigue sana.
        val temporal = File(carpeta, archivo(tipo).name + ".tmp")
        try {
            temporal.writeText(raiz.toString())
            if (!temporal.renameTo(archivo(tipo))) temporal.delete()
        } catch (_: Exception) {
            temporal.delete()
        }
    }

    companion object {
        private const val PREFIJO = "catalogo-"
        private const val VERSION = 2L

        fun borrarTodo(carpeta: File) {
            carpeta.listFiles { f -> f.name.startsWith(PREFIJO) }?.forEach { it.delete() }
        }
    }
}
