package tv.kumikitv.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import tv.kumikitv.app.datos.Elemento
import tv.kumikitv.app.datos.Historial
import tv.kumikitv.app.datos.Tipo
import java.io.ByteArrayOutputStream
import kotlin.math.sin
import kotlin.random.Random

/** Catálogo inventado, con carátulas dibujadas aquí mismo: para ver la app llena sin una cuenta ni carteles ajenos. */
class Muestra(private val servidor: ServidorFalso) {
    private val peliculas = listOf(
        "El faro de noviembre (2025)", "Los gatos del puerto (2024)", "Marea roja en Tampico (2025)", "Diecisiete lunas (2023)",
        "La última función (2024)", "Cartas a Matilde (2022)", "Bajo el puente (2025)", "Niebla (2021)",
        "El ladrón de relojes y la ciudad que se quedó dormida (2024)", "Órbita (2025)", "Verano sin ti (2020)", "Casa de sal (2023)",
        "Tren nocturno (2024)", "La receta secreta de la abuela Chayo (2022)", "Cero absoluto (2025)", "Jaguar (2024)",
    )
    private val series = listOf(
        "Guardianes de la costa (2023)", "Barrio Norte (2024)", "Señales (2025)", "La familia Roble (2021)", "Código abierto (2024)",
        "Detective Luna (2022)", "Horizonte (2025)", "Los del 8 (2023)", "Sazón (2024)",
    )
    private val canales = listOf(
        "Noticias 24", "Canal Puerto", "Deportes Uno", "Cine Estelar", "Kids Club", "Música Total", "Cocina TV", "Fútbol Max",
        "Documentales HD", "Canal del Norte", "Novelas", "Retro TV",
    )
    /** Ids que responden sin ficha, con error, o sin tráiler. */
    private val sinFicha = "8"

    private fun foto(clase: String, n: Int) = "${servidor.url}/img/$clase/$n.png"

    init {
        servidor.imagen = { ruta ->
            if (!ruta.startsWith("/img/")) null else {
                val (clase, archivo) = ruta.removePrefix("/img/").split("/")
                dibujar(clase, archivo.removeSuffix(".png").toInt())
            }
        }
        servidor.responder = { ruta ->
            val id = Regex("_id=(\\d+)").find(ruta)?.groupValues?.get(1)?.toInt() ?: 0
            when {
                ruta.startsWith("/live/") || ruta.startsWith("/movie/") || ruta.startsWith("/series/") -> 404 to ""
                "get_vod_info" in ruta && id.toString() == sinFicha -> 200 to """{"info":[]}"""
                "get_vod_info" in ruta && id == 12 -> 500 to ""
                "get_vod_info" in ruta -> 200 to """{"info":{"plot":"Cuando el último farero del puerto desaparece, su nieta vuelve a la costa para encender la luz una noche más. Lo que encuentra en el cuaderno de bitácora cambia lo que el pueblo creía saber de la tormenta de 1985, y de la familia que se quedó esperando en el muelle.",
                    "genre":"Drama, Misterio","releasedate":"2025-11-02","rating":"7.8","cast":"Lucía Arce, Tomás Beltrán, Inés Cordero, Joaquín del Valle, Marina Esparza","director":"Renata Fuentes",
                    "duration_secs":6720,"mpaa_rating":"PG-13","country":"México",${if (id == 3) "" else "\"youtube_trailer\":\"aqz-KE-bpKQ\","}"backdrop_path":["${foto("fondo", id)}"],"cover_big":"${foto("pelicula", id)}"}}"""
                "get_series_info" in ruta -> 200 to """{"info":{"plot":"Cinco guardacostas, un puerto que nunca duerme y un caso que nadie quiere reabrir. Cada temporada sigue una marea distinta.",
                    "genre":"Acción, Drama","releaseDate":"2023-03-14","rating":"8.4","cast":"Sofía Galván, Iván Herrera, Paula Ibarra","director":"Marco Juárez","episode_run_time":"48","youtube_trailer":"aqz-KE-bpKQ","backdrop_path":["${foto("fondo", 20 + id)}"]},
                    "episodes":{${(1..3).joinToString(",") { t -> "\"$t\":[" + titulos.withIndex().joinToString(",") { (i, titulo) -> """{"id":"${id * 1000 + t * 100 + i + 1}","episode_num":${i + 1},"title":"$titulo","container_extension":"mkv","info":{"duration_secs":${2700 + i * 120},"plot":"La marea trae algo más que redes vacías y el equipo tiene que elegir a quién creerle.","movie_image":"${foto("fondo", 40 + t * 10 + i)}"}}""" } + "]" }}}}"""
                "get_live_categories" in ruta -> 200 to categorias("México", "Deportes", "Infantiles", "Cine")
                "get_vod_categories" in ruta -> 200 to categorias("Estrenos", "Acción", "Drama", "Comedia", "Terror", "Familiar", "Documentales", "Clásicos", "Animación")
                "get_series_categories" in ruta -> 200 to categorias("Estrenos", "Drama", "Comedia")
                "get_live_streams" in ruta -> 200 to filas(canales, "stream_id", "stream_icon", "canal", 4)
                "get_vod_streams" in ruta -> 200 to filas(peliculas, "stream_id", "stream_icon", "pelicula", 9)
                "get_series" in ruta -> 200 to filas(series, "series_id", "cover", "serie", 3)
                else -> 200 to """{"user_info":{"auth":1,"status":"Active","username":"ana","exp_date":"${System.currentTimeMillis() / 1000 + 86400 * 23}","max_connections":"2","active_cons":"1","allowed_output_formats":["ts"]}}"""
            }
        }
    }

    private fun categorias(vararg nombres: String) =
        nombres.withIndex().joinToString(",", "[", "]") { (i, n) -> """{"category_id":"${i + 1}","category_name":"$n"}""" }

    private fun filas(nombres: List<String>, id: String, imagen: String, clase: String, grupos: Int) =
        nombres.withIndex().joinToString(",", "[", "]") { (i, n) ->
            """{"num":${i + 1},"name":"$n","$id":${i + 1},"$imagen":"${foto(clase, i + 1)}","category_id":"${i % grupos + 1}","container_extension":"mkv",
               "added":"${1_700_000_000 + i}","last_modified":"${1_700_000_000 + i}","rating":"${6 + i % 4}.${i % 10}"}"""
        }

    /** Dos películas y dos series a medias, y cuatro canales recientes. */
    fun historial(): Historial {
        val min = 60_000L
        fun pelicula(n: Int) = Elemento(Tipo.PELICULA, "$n", peliculas[n - 1], "$n", "mkv", foto("pelicula", n))
        fun capitulo(serie: Int, t: Int, n: Int) = Elemento(Tipo.SERIE, "${serie * 1000 + t * 100 + n}", titulos[n - 1], "", "mkv",
            foto("fondo", 40 + t * 10 + n - 1), episodio = true, serie = series[serie - 1].substringBefore(" ("), temporada = t, capitulo = n,
            duracion = "47 min", serieId = "$serie", serieImagen = foto("serie", serie))
        var h = Historial()
        for (n in listOf(5, 8, 4, 2)) h = h.anotarCanal(Elemento(Tipo.VIVO, "$n", canales[n - 1], "$n", "ts", foto("canal", n)))
        return h.anotar(pelicula(9), 20 * min, 118 * min, null, 1)
            .anotar(capitulo(2, 1, 1), 46 * min, 47 * min, capitulo(2, 1, 2), 2)
            .anotar(capitulo(1, 2, 1), 45 * min, 45 * min, capitulo(1, 2, 2), 4)
            .anotar(capitulo(1, 2, 2), 18 * min, 47 * min, capitulo(1, 2, 3), 6)
            .anotar(pelicula(1), 74 * min, 112 * min, null, 8)
    }

    private companion object {
        val titulos = listOf("La primera guardia", "Viento del este", "El hombre del muelle siete y la carta que llegó tarde", "Aguas bajas", "Regreso", "Luz de bengala")
    }

    /** Paisajes nocturnos abstractos, distintos para cada número. */
    private fun dibujar(clase: String, n: Int): ByteArray {
        val (w, h) = when (clase) { "fondo" -> 640 to 360; "canal" -> 160 to 110; else -> 300 to 450 }
        val azar = Random(clase.hashCode() * 31 + n)
        val tono = azar.nextFloat() * 360
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun color(giro: Float, s: Float, v: Float) = Color.HSVToColor(floatArrayOf((tono + giro + 360) % 360, s, v))
        if (clase == "canal") {
            p.color = color(0f, .65f, .95f)
            p.textSize = 54f; p.textAlign = Paint.Align.CENTER; p.isFakeBoldText = true
            c.drawText(canales.getOrElse(n - 1) { "TV" }.split(" ").joinToString("") { it.take(1) }, w / 2f, h / 2f + 19, p)
        } else {
            p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), color(0f, .7f, .25f), color(50f, .65f, .85f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            p.shader = null
            p.color = color(40f, .2f, 1f)
            c.drawCircle(w * (.25f + azar.nextFloat() * .5f), h * .34f, w * (.08f + azar.nextFloat() * .1f), p)
            for (capa in 0..3) {
                p.color = color(20f - capa * 12f, .6f, .5f - capa * .11f)
                val fase = azar.nextFloat() * 9
                val lomas = Path().apply {
                    moveTo(0f, h.toFloat())
                    for (x in 0..w step 6) lineTo(x.toFloat(), h * (.52f + capa * .12f) + sin(x / (w / (4f + capa)) + fase) * h * .06f)
                    lineTo(w.toFloat(), h.toFloat()); close()
                }
                c.drawPath(lomas, p)
            }
        }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 90, it) }.toByteArray()
    }
}
