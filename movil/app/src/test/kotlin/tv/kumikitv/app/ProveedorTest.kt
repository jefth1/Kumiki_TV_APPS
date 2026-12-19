package tv.kumikitv.app

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.kumikitv.app.datos.AccesoRechazado
import tv.kumikitv.app.datos.Credenciales
import tv.kumikitv.app.datos.ErrorProveedor
import tv.kumikitv.app.datos.Proveedor
import tv.kumikitv.app.datos.Tipo
import tv.kumikitv.app.datos.coincide
import tv.kumikitv.app.datos.normalizar

class ProveedorTest {
    private val servidor = ServidorFalso()

    @After fun cerrar() = servidor.close()

    private fun proveedor() = Proveedor(Credenciales.desde(servidor.url, "ana", "cl&ve 1"))

    @Test fun `admite varios grupos por canal sin repetirlo y omite categorias vacias`() {
        servidor.responder = { ruta ->
            200 to if ("get_live_categories" in ruta) """[
                {"category_id":5,"category_name":"Noticias"},{"category_id":"7","category_name":"México"},
                {"category_id":9,"category_name":"Vacía"}
            ]""" else """[
                {"name":"Uno","stream_id":1,"category_id":"7","category_ids":[7,5,"5",null]},
                {"name":"Dos","stream_id":2,"category_id":5},{"name":"Tres","stream_id":3}
            ]"""
        }
        val p = proveedor()
        val canales = p.catalogo(Tipo.VIVO)
        val grupos = agrupar(canales, p.categorias(Tipo.VIVO))
        assertEquals(3, canales.size)
        assertEquals(listOf("Noticias", "México"), grupos.map { it.nombre })
        assertEquals(listOf("Uno", "Dos"), grupos.first().elementos.map { it.nombre })
        assertEquals("Uno", grupos.last().elementos.single().nombre)
    }

    @Test fun `sin esquema se usa https`() {
        val c = Credenciales.desde(" ejemplo.tv:8443/ ", " ana ", "x")
        assertEquals("https://ejemplo.tv:8443", c.servidor)
        assertEquals("ana", c.usuario)
        assertFalse(c.sinCifrar)
    }

    @Test fun `un enlace M3U llena usuario y contraseña`() {
        val c = Credenciales.desde("http://ejemplo.tv:8080/get.php?username=ana&password=a%26b&type=m3u_plus", "", "")
        assertEquals("http://ejemplo.tv:8080", c.servidor)
        assertEquals("ana", c.usuario)
        assertEquals("a&b", c.clave)
        assertTrue(c.sinCifrar)
    }

    @Test fun `rechaza direcciones invalidas y datos vacios`() {
        for (malo in listOf("", "ftp://x.tv", "https://u:p@x.tv", "hola mundo")) {
            assertThrows(malo, ErrorProveedor::class.java) { Credenciales.desde(malo, "a", "b") }
        }
        assertThrows(ErrorProveedor::class.java) { Credenciales.desde("x.tv", "", "") }
    }

    @Test fun `lee la cuenta y manda la contraseña codificada`() {
        servidor.responder = { 200 to """{"user_info":{"auth":1,"status":"Active","allowed_output_formats":["m3u8","ts"]}}""" }
        assertEquals("m3u8", proveedor().cuenta().formatoVivo)
        assertEquals("/player_api.php?username=ana&password=cl%26ve%201", servidor.pedidos.single())
    }

    @Test fun `cuenta vencida o clave mala se explican`() {
        servidor.responder = { 200 to """{"user_info":{"auth":0}}""" }
        assertThrows(AccesoRechazado::class.java) { proveedor().cuenta() }
        servidor.responder = { 200 to """{"user_info":{"auth":"1","status":"Expired"}}""" }
        val e = assertThrows(AccesoRechazado::class.java) { proveedor().cuenta() }
        assertTrue("venció" in e.message!!)
    }

    @Test fun `respuestas ilegibles y codigos de error`() {
        servidor.responder = { 200 to "<html>no</html>" }
        assertThrows(ErrorProveedor::class.java) { proveedor().cuenta() }
        servidor.responder = { 500 to "" }
        val e = assertThrows(ErrorProveedor::class.java) { proveedor().cuenta() }
        assertTrue("500" in e.message!!)
    }

    @Test fun `el catalogo tolera filas rotas y arma direcciones`() {
        servidor.responder = { 200 to """[{"num":"7","name":"Canal 7","stream_id":70},{"name":"","stream_id":1},
            {"name":"Sin id"},null,{"num":8,"name":"Ocho","stream_id":"80"},{"name":"Repetido","stream_id":80}]""" }
        val p = proveedor()
        val lista = p.catalogo(Tipo.VIVO)
        assertEquals(listOf("Canal 7", "Ocho"), lista.map { it.nombre })
        assertEquals("${servidor.url}/live/ana/cl%26ve%201/70.ts", p.direccion(lista[0], "ts"))
        assertThrows(ErrorProveedor::class.java) { p.direccion(lista[0], "ts/../x") }
    }

    @Test fun `un formato raro no llega al reproductor`() {
        servidor.responder = { 200 to """[{"name":"A","stream_id":1,"container_extension":"../x"},{"name":"B","stream_id":2,"container_extension":"mkv"}]""" }
        assertEquals(listOf("mp4", "mkv"), proveedor().catalogo(Tipo.PELICULA).map { it.extension })
    }

    @Test fun `las series usan series_id y cover y no se reproducen como episodios`() {
        servidor.responder = { 200 to """[
            {"name":"Noche","series_id":5,"cover":"https://ejemplo.test/poster.jpg","plot":"Un viaje."},
            {"name":"Sin ID de serie","stream_id":7},
            {"name":"Sin cartel","series_id":6,"cover":"file:///privado.png"}
        ]""" }
        val p = proveedor()
        val series = p.catalogo(Tipo.SERIE)
        assertTrue(servidor.pedidos.single().endsWith("action=get_series"))
        assertEquals(listOf("5", "6"), series.map { it.id })
        assertEquals("https://ejemplo.test/poster.jpg", series.first().imagen)
        assertEquals("Un viaje.", series.first().sinopsis)
        assertEquals("", series.last().imagen)
        assertThrows(ErrorProveedor::class.java) { p.direccion(series.first(), "mp4") }
    }

    @Test fun `buscar ignora acentos`() {
        assertTrue(coincide("accion mexico", normalizar("Acción  de México")))
        assertFalse(coincide("accion peru", normalizar("Acción de México")))
        assertFalse(coincide("  ", "algo"))
    }
}
