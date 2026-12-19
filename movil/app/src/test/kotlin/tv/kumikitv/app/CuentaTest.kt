package tv.kumikitv.app

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import tv.kumikitv.app.datos.CacheCatalogo
import tv.kumikitv.app.datos.Credenciales
import tv.kumikitv.app.datos.Cuenta
import tv.kumikitv.app.datos.ErrorProveedor
import tv.kumikitv.app.datos.Proveedor
import tv.kumikitv.app.datos.Tipo
import java.util.TimeZone

class CuentaTest {
    @get:Rule val carpeta = TemporaryFolder()
    private val servidor = ServidorFalso()
    private val mexico = TimeZone.getTimeZone("America/Mexico_City")

    @After fun cerrar() = servidor.close()

    // 16 dic 2026, 23:30 en Ciudad de México (05:30 UTC del día 17).
    private val ahora = 1_797_485_400_000L

    private fun vence(segundosDesdeAhora: Long) = Cuenta(emptyList(), vence = ahora / 1000 + segundosDesdeAhora)

    @Test fun `cuenta dias de calendario, no bloques de 24 horas`() {
        assertEquals(0, vence(10 * 60).diasRestantes(ahora, mexico))          // 23:40 de hoy
        assertEquals("Vence hoy", vence(10 * 60).plazo(ahora, mexico))
        assertEquals(1, vence(60 * 60).diasRestantes(ahora, mexico))           // 00:30 de mañana
        assertEquals("Queda 1 día", vence(60 * 60).plazo(ahora, mexico))
        assertEquals("Quedan 30 días", vence(30L * 86_400).plazo(ahora, mexico))
        assertEquals("Ya venció", vence(-60).plazo(ahora, mexico))
        assertEquals("Sin fecha de vencimiento", Cuenta(emptyList()).plazo(ahora, mexico))
        assertNull(Cuenta(emptyList()).diasRestantes(ahora, mexico))
    }

    @Test fun `lee los datos del servicio que manda el proveedor`() {
        servidor.responder = {
            200 to """{"user_info":{"username":"ana","auth":1,"status":"Active","exp_date":"1800000000",
                "is_trial":"0","active_cons":"1","max_connections":"2","created_at":"1700000000",
                "allowed_output_formats":["m3u8"]}}"""
        }
        val cuenta = Proveedor(Credenciales.desde(servidor.url, "ana", "x")).cuenta()
        assertEquals("ana", cuenta.usuario)
        assertEquals("Activa", cuenta.estadoLegible)
        assertEquals(1_800_000_000L, cuenta.vence)
        assertEquals(1_700_000_000L, cuenta.creada)
        assertEquals(2, cuenta.conexionesMax)
        assertEquals(1, cuenta.conexionesActivas)
    }

    @Test fun `vencimiento vacio o nulo no inventa una fecha`() {
        for (valor in listOf("null", "\"\"", "\"0\"", "\"abc\"")) {
            servidor.responder = { 200 to """{"user_info":{"auth":1,"status":"Active","exp_date":$valor,"is_trial":"1"}}""" }
            val cuenta = Proveedor(Credenciales.desde(servidor.url, "a", "b")).cuenta()
            assertNull(valor, cuenta.vence)
            assertEquals("De prueba", cuenta.estadoLegible)
        }
    }

    @Test fun `el catalogo acepta espacios antes de la lista y rechaza lo que no es lista`() {
        val p = Proveedor(Credenciales.desde(servidor.url, "a", "b"))
        servidor.responder = { 200 to "\n  [{\"name\":\"Uno\",\"stream_id\":1}]" }
        assertEquals(listOf("Uno"), p.catalogo(Tipo.VIVO).map { it.nombre })
        servidor.responder = { 200 to """{"user_info":{"auth":0}}""" }
        assertThrows(ErrorProveedor::class.java) { p.catalogo(Tipo.VIVO) }
        servidor.responder = { 200 to "[{\"name\":\"roto\"" }
        assertThrows(ErrorProveedor::class.java) { p.catalogo(Tipo.VIVO) }
    }

    @Test fun `la copia guardada del catalogo vuelve igual y no lleva la contraseña`() {
        servidor.responder = {
            200 to """[{"num":"5","name":"Cine «Ñ»","stream_id":9,"container_extension":"mkv",
                "stream_icon":"https://img.tv/a.jpg","category_id":"3","category_ids":[3,4]}]"""
        }
        val c = Credenciales.desde(servidor.url, "ana", "clave-secreta")
        val elementos = Proveedor(c).catalogo(Tipo.PELICULA)
        val cache = CacheCatalogo(carpeta.root, c)
        cache.guardar(Tipo.PELICULA, elementos, mapOf("3" to "Acción"), 1234L)
        val leido = cache.leer(Tipo.PELICULA)!!
        assertEquals(elementos, leido.elementos)
        assertEquals(mapOf("3" to "Acción"), leido.nombres)
        assertEquals(1234L, leido.fecha)
        assertNull(cache.leer(Tipo.SERIE))
        val texto = carpeta.root.listFiles()!!.joinToString { it.readText() }
        assertTrue("clave-secreta" !in texto && servidor.url !in texto)
        // Otra cuenta no ve la copia de esta.
        assertNull(CacheCatalogo(carpeta.root, Credenciales.desde(servidor.url, "beto", "x")).leer(Tipo.PELICULA))
        CacheCatalogo.borrarTodo(carpeta.root)
        assertNull(cache.leer(Tipo.PELICULA))
    }
}
