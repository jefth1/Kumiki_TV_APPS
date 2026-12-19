package tv.kumikitv.app

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.kumikitv.app.datos.Credenciales
import tv.kumikitv.app.datos.Elemento
import tv.kumikitv.app.datos.Proveedor
import tv.kumikitv.app.datos.Tipo
import tv.kumikitv.app.datos.idYoutube

class FichaTest {
    private val servidor = ServidorFalso()
    @After fun cerrar() = servidor.close()
    private fun proveedor() = Proveedor(Credenciales.desde(servidor.url, "ana", "x"))
    private val pelicula = Elemento(Tipo.PELICULA, "9", "Niebla (2024)", "", "mkv", imagen = "https://img/lista.jpg", calificacion = 6f)

    @Test fun `lee descripcion, calificacion y trailer de una pelicula`() {
        servidor.responder = { 200 to """{"info":{"plot":"Un faro apagado.","genre":"Misterio","releasedate":"2024-05-02",
            "rating":"7.8","cast":"Ana Ruiz, Leo Paz","director":"Eva Sol, Eva Sol","duration_secs":6720,"youtube_trailer":"abcDEF12_-3",
            "backdrop_path":["https://img/fondo.jpg"],"cover_big":"https://img/grande.jpg","mpaa_rating":"PG-13"},"movie_data":{}}""" }
        val f = proveedor().detalle(pelicula).ficha
        assertTrue(servidor.pedidos.single().endsWith("action=get_vod_info&vod_id=9"))
        assertEquals("Un faro apagado.", f.sinopsis)
        assertEquals(7.8f, f.calificacion!!, .001f)
        assertEquals("abcDEF12_-3", f.trailer)
        assertEquals("1 h 52 min", f.duracion)
        assertEquals("2024", f.estreno)
        assertEquals("https://img/fondo.jpg", f.fondo)
        assertEquals("https://img/grande.jpg", f.imagen)
        assertEquals("PG-13", f.clasificacion)
        assertEquals("Ana Ruiz, Leo Paz", f.reparto)
        assertEquals("Eva Sol", f.direccion)
    }

    @Test fun `sin ficha del proveedor queda lo del catalogo`() {
        // Muchos paneles mandan «info» como lista vacía cuando no tienen nada.
        servidor.responder = { 200 to """{"info":[],"movie_data":{"stream_id":9}}""" }
        val f = proveedor().detalle(pelicula).ficha
        assertEquals(6f, f.calificacion!!, 0f)
        assertEquals("https://img/lista.jpg", f.imagen)
        assertEquals("", f.sinopsis + f.trailer + f.fondo)
    }

    @Test fun `entiende calificaciones raras y no inventa ceros`() {
        fun nota(json: String): Float? {
            servidor.responder = { 200 to """{"info":{$json}}""" }
            return proveedor().detalle(pelicula.copy(calificacion = null)).ficha.calificacion
        }
        assertNull(nota(""""rating":"0""""))
        assertNull(nota(""""rating":"N/A""""))
        assertEquals(7.5f, nota(""""rating":"7,5"""")!!, 0f)
        assertEquals(8.2f, nota(""""rating":82""")!!, .001f)
        assertEquals(8f, nota(""""rating":"","rating_5based":4""")!!, 0f)
    }

    @Test fun `el trailer puede venir como codigo o como enlace`() {
        assertEquals("abcDEF12_-3", idYoutube(" abcDEF12_-3 "))
        assertEquals("abcDEF12_-3", idYoutube("https://www.youtube.com/watch?v=abcDEF12_-3&t=4"))
        assertEquals("abcDEF12_-3", idYoutube("https://youtu.be/abcDEF12_-3"))
        assertEquals("abcDEF12_-3", idYoutube("https://www.youtube.com/embed/abcDEF12_-3?rel=0"))
        for (malo in listOf("", "null", "abc", "'});alert(1)//", "https://otro.com/x")) assertEquals("", idYoutube(malo))
    }

    @Test fun `una serie trae ficha y capitulos en una sola peticion`() {
        servidor.responder = { 200 to """{"info":{"plot":"Guardianes de un faro.","rating":"8.1","releaseDate":"2023-01-10",
            "youtube_trailer":"https://youtu.be/abcDEF12_-3","backdrop_path":"https://img/f.jpg","episode_run_time":"48"},
            "episodes":{"1":[{"id":"11","episode_num":1,"title":"Piloto"}]}}""" }
        val d = proveedor().detalle(Elemento(Tipo.SERIE, "5", "Faro", "", "", imagen = "https://img/s.jpg"))
        assertEquals(1, servidor.pedidos.size)
        assertEquals("Guardianes de un faro.", d.ficha.sinopsis)
        assertEquals("abcDEF12_-3", d.ficha.trailer)
        assertEquals("48 min", d.ficha.duracion)
        assertEquals("https://img/f.jpg", d.ficha.fondo)
        assertEquals("5", d.capitulos.single().serieId)
        assertEquals("https://img/s.jpg", d.capitulos.single().serieImagen)
    }

    @Test fun `lo nuevo sale ordenado y sin contenido para adultos`() {
        fun e(id: Int, agregado: Long, categoria: String, adultos: Boolean = false, imagen: String = "https://img/$id.jpg") =
            Elemento(Tipo.PELICULA, "$id", "Título $id", "", "mp4", imagen, categorias = setOf(categoria), agregado = agregado, adultos = adultos)
        val lista = listOf(e(1, 10, "a"), e(2, 30, "a"), e(3, 40, "x"), e(4, 50, "a", adultos = true), e(5, 60, "a", imagen = ""),
            e(6, 0, "a"), e(7, 20, "b"), e(8, 70, "y"))
        val nombres = mapOf("a" to "Acción", "b" to "Drama 2018", "x" to "XXX", "y" to "Adultos +18")
        assertEquals(listOf("2", "7", "1"), novedades(lista, nombres).map { it.id })
    }
}
