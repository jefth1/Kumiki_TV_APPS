package tv.kumikitv.app

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.kumikitv.app.datos.Credenciales
import tv.kumikitv.app.datos.Elemento
import tv.kumikitv.app.datos.ErrorProveedor
import tv.kumikitv.app.datos.Proveedor
import tv.kumikitv.app.datos.Tipo
import tv.kumikitv.app.datos.limpiarCapitulo

class SeriesTest {
    private val servidor = ServidorFalso()
    @After fun cerrar() = servidor.close()

    private val serie = Elemento(Tipo.SERIE, "77", "Horizonte", "", "mp4", imagen = "https://img/s.jpg")

    @Test fun `temporadas agrupadas por numero, en orden y con nombres limpios`() {
        servidor.responder = {
            200 to """{"seasons":[{"season_number":2,"name":"Segunda"}],
              "episodes":{"2":[{"id":"202","episode_num":2,"title":"Horizonte - S02E02 - Final","container_extension":"mkv"},
                               {"id":"201","episode_num":1,"title":"Horizonte - S02E01","info":{"duration":"00:44:40"}}],
                          "1":[{"id":"101","episode_num":"1","title":"Piloto","info":{"duration_secs":"3600","movie_image":"https://img/e.jpg"}},
                               {"id":"x","episode_num":2,"title":"roto"}]}}"""
        }
        val p = Proveedor(Credenciales.desde(servidor.url, "ana", "x"))
        val t = p.detalle(serie).temporadas
        assertEquals(listOf(1, 2), t.map { it.numero })
        assertEquals(listOf("Temporada 1", "Segunda"), t.map { it.nombre })
        assertEquals(listOf("Piloto"), t[0].capitulos.map { it.nombre })
        assertEquals(listOf("Capítulo 1", "Final"), t[1].capitulos.map { it.nombre })
        assertEquals("1 h", t[0].capitulos[0].duracion)
        assertEquals("45 min", t[1].capitulos[0].duracion)
        assertEquals("https://img/e.jpg", t[0].capitulos[0].imagen)
        assertEquals("https://img/s.jpg", t[1].capitulos[0].imagen)
        assertEquals("Horizonte · T2 E2", t[1].capitulos[1].tituloCompleto)
        assertTrue(servidor.pedidos.single().endsWith("action=get_series_info&series_id=77"))
        // Un capítulo se reproduce por la ruta de series con su propio id; la serie completa no.
        assertEquals("${servidor.url}/series/ana/x/202.mkv", p.direccion(t[1].capitulos[1], "mkv"))
        assertThrows(ErrorProveedor::class.java) { p.direccion(serie, "mp4") }
    }

    @Test fun `tambien entiende capitulos como lista de listas`() {
        servidor.responder = { 200 to """{"episodes":[[{"id":"1","episode_num":1,"title":"Uno"}],[{"id":"2","episode_num":1,"title":"Dos"}]]}""" }
        val t = Proveedor(Credenciales.desde(servidor.url, "a", "b")).detalle(serie).temporadas
        assertEquals(listOf(1, 2), t.map { it.numero })
        servidor.responder = { 200 to """{"episodes":[]}""" }
        assertEquals(emptyList<Any>(), Proveedor(Credenciales.desde(servidor.url, "a", "b")).detalle(serie).temporadas)
    }

    @Test fun `junta temporadas y capitulos repetidos`() {
        servidor.responder = { 200 to """{"episodes":{"1":[{"id":"1","episode_num":1,"season":1,"title":"Uno"},{"id":"1","episode_num":1,"season":1,"title":"Uno"}],
            "2":[{"id":"2","episode_num":2,"season":1,"title":"Dos"}]}}""" }
        val t = Proveedor(Credenciales.desde(servidor.url, "a", "b")).detalle(serie).temporadas
        assertEquals(listOf("1", "2"), t.single().capitulos.map { it.id })
    }

    @Test fun `limpia nombres de capitulo`() {
        assertEquals("El regreso", limpiarCapitulo("Mi Serie - S01E03 - El regreso", "Mi serie", 3))
        assertEquals("El regreso", limpiarCapitulo("1x03 El regreso", "Otra", 3))
        assertEquals("Capítulo 4", limpiarCapitulo("Mi Serie S01 E04", "Mi Serie", 4))
        assertEquals("Capítulo 5", limpiarCapitulo("", "x", 5))
        assertEquals("Día de la Libertad", limpiarCapitulo("Silo - S01E01 - Día de la Libertad", "Silo (2023)", 1))
        assertEquals("La fuga", limpiarCapitulo("Silo (2023) S01E09 La fuga", "Silo", 9))
        assertEquals("Express", limpiarCapitulo("Express", "Otra", 2))
        assertEquals("Capítulo 1", limpiarCapitulo("Silo S01E01", "Silo", 1))
    }
}
