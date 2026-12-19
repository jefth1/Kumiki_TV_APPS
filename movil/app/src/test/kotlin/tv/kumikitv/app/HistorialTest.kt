package tv.kumikitv.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import tv.kumikitv.app.datos.ArchivoHistorial
import tv.kumikitv.app.datos.Credenciales
import tv.kumikitv.app.datos.Elemento
import tv.kumikitv.app.datos.Historial
import tv.kumikitv.app.datos.Tipo

class HistorialTest {
    @get:Rule val carpeta = TemporaryFolder()

    private val pelicula = Elemento(Tipo.PELICULA, "9", "Niebla (2024)", "", "mkv", imagen = "https://img/n.jpg", calificacion = 7.4f)
    private val canal = Elemento(Tipo.VIVO, "9", "Canal Nueve", "9", "ts")
    private fun cap(t: Int, n: Int, serie: String = "5") = Elemento(
        Tipo.SERIE, "$serie$t$n", "Parte $n", "", "mkv", episodio = true, serie = "Faro $serie",
        temporada = t, capitulo = n, serieId = serie, serieImagen = "https://img/f.jpg",
    )
    private val min = 60_000L

    @Test fun `una pelicula a medias se puede retomar y al terminar sale de la fila`() {
        var h = Historial().anotar(pelicula, 5_000, 100 * min, null, 1)
        assertTrue("abrirla por curiosidad no cuenta", h.seguirViendo.isEmpty())
        h = h.anotar(pelicula, 40 * min, 100 * min, null, 2)
        assertEquals(40 * min, h.posicion(pelicula))
        assertEquals(.4f, h.seguirViendo.single().fraccion, .001f)
        assertEquals(60, h.seguirViendo.single().minutosRestantes)
        h = h.anotar(pelicula, 95 * min, 100 * min, null, 3)
        assertTrue(h.seguirViendo.isEmpty())
        assertEquals("ya vista: empieza de cero", 0, h.posicion(pelicula))
        // Volver a ponerla la regresa a la fila.
        assertEquals(1, h.anotar(pelicula, 10 * min, 100 * min, null, 4).seguirViendo.size)
    }

    @Test fun `abrir algo y salir en segundos no borra donde iba`() {
        val h = Historial().anotar(pelicula, 40 * min, 100 * min, null, 1)
        assertSame(h, h.anotar(pelicula, 3_000, 100 * min, null, 2))
    }

    @Test fun `de una serie solo aparece lo que toca y al terminar un capitulo pasa al siguiente`() {
        var h = Historial().anotar(cap(1, 1), 20 * min, 50 * min, cap(1, 2), 1)
            .anotar(cap(1, 2), 10 * min, 50 * min, cap(1, 3), 2)
            .anotar(pelicula, 10 * min, 100 * min, null, 3)
        assertEquals(listOf("Niebla (2024)", "Parte 2"), h.seguirViendo.map { it.elemento.nombre })
        h = h.anotar(cap(1, 2), 49 * min, 50 * min, cap(1, 3), 4)
        assertTrue(h.de(cap(1, 2))!!.visto)
        val toca = h.seguirViendo.first()
        assertEquals("Parte 3", toca.elemento.nombre)
        assertEquals(0L, toca.posicion)
        assertEquals("Parte 3", h.siguienteDe(Elemento(Tipo.SERIE, "5", "Faro", "", ""))!!.elemento.nombre)
        // Último capítulo: la serie sale de la fila.
        h = h.anotar(cap(1, 3), 50 * min, 50 * min, null, 5)
        assertEquals(listOf("Niebla (2024)"), h.seguirViendo.map { it.elemento.nombre })
        assertNull(h.siguienteDe(Elemento(Tipo.SERIE, "5", "Faro", "", "")))
    }

    @Test fun `quitar una serie la oculta sin borrar lo visto ni tocar a las demas`() {
        var h = Historial().anotar(cap(1, 1), 20 * min, 50 * min, null, 1)
            .anotar(cap(1, 1, "6"), 49 * min, 50 * min, cap(1, 2, "6"), 2)
        h = h.quitar(h.seguirViendo.first())
        assertEquals(listOf("Faro 5"), h.seguirViendo.map { it.elemento.serie })
        assertTrue(h.de(cap(1, 1, "6"))!!.visto)
        assertEquals("Parte 2", h.siguienteDe(Elemento(Tipo.SERIE, "6", "Faro", "", ""))!!.elemento.nombre)
        // Si la vuelve a poner, regresa a la fila.
        h = h.anotar(cap(1, 2, "6"), 5 * min, 50 * min, null, 3)
        assertEquals(listOf("Faro 6", "Faro 5"), h.seguirViendo.map { it.elemento.serie })
    }

    @Test fun `los canales van del mas reciente al mas antiguo, sin repetir`() {
        var h = Historial()
        for (n in 1..14) h = h.anotarCanal(canal.copy(id = "$n"))
        h = h.anotarCanal(canal.copy(id = "10"))
        assertEquals(listOf("10", "14", "13"), h.canales.take(3).map { it.id })
        assertEquals(12, h.canales.size)
        assertSame("un canal nunca guarda avance", h, h.anotar(canal, 40 * min, 0, null, 9))
    }

    @Test fun `se guarda por cuenta, sin credenciales, y sobrevive a un archivo roto`() {
        val ana = Credenciales("https://servidor.tv", "ana", "clave-de-ana")
        val h = Historial().anotar(pelicula, 40 * min, 100 * min, null, 1)
            .anotar(cap(2, 3), 49 * min, 50 * min, cap(2, 4), 2).anotarCanal(canal)
        ArchivoHistorial(carpeta.root, ana).guardar(h)
        val leido = ArchivoHistorial(carpeta.root, ana).leer()
        assertEquals(h.avances, leido.avances)
        assertEquals(h.canales, leido.canales)
        assertEquals(h.seguirViendo, leido.seguirViendo)
        assertTrue(ArchivoHistorial(carpeta.root, Credenciales("https://servidor.tv", "beto", "x")).leer().avances.isEmpty())
        val archivo = carpeta.root.listFiles()!!.single()
        for (secreto in listOf("servidor.tv", "clave-de-ana")) assertFalse(secreto in archivo.readText() + archivo.name)
        archivo.writeText("{roto")
        assertTrue(ArchivoHistorial(carpeta.root, ana).leer().avances.isEmpty())
    }
}
