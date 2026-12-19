package tv.kumikitv.app.datos

import java.text.Normalizer

private val MARCAS = Regex("\\p{M}+")
private val ESPACIOS = Regex("\\s+")

/** Minúsculas y sin acentos, para buscar «peliculas» y «Películas» igual. */
fun normalizar(texto: String): String =
    Normalizer.normalize(texto, Normalizer.Form.NFKD)
        .replace(MARCAS, "")
        .lowercase()
        .replace(ESPACIOS, " ")
        .trim()

/** Todas las palabras de la consulta deben aparecer en el nombre ya normalizado. */
fun coincide(consulta: String, nombreNormalizado: String): Boolean =
    normalizar(consulta).split(" ").filter { it.isNotEmpty() }
        .let { palabras -> palabras.isNotEmpty() && palabras.all { it in nombreNormalizado } }
