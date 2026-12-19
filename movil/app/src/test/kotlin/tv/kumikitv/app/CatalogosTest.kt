package tv.kumikitv.app

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tv.kumikitv.app.datos.Tipo

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CatalogosTest {
    private val servidor = ServidorFalso().also { Muestra(it) }

    @After fun cerrar() = servidor.close()

    private fun hasta(que: () -> String, listo: () -> Boolean) {
        val limite = System.nanoTime() + 10_000_000_000
        while (!listo()) {
            shadowOf(Looper.getMainLooper()).idle()
            if (System.nanoTime() > limite) fail(que())
            Thread.sleep(5)
        }
    }

    private val modelo by lazy { Modelo(ApplicationProvider.getApplicationContext<Application>()) }
    private fun lista(tipo: Tipo) = modelo.listas[tipo] as? EstadoLista.Lista

    private fun entrar() {
        hasta({ "No pidió entrar: ${modelo.pantalla}" }) { modelo.pantalla is Pantalla.Entrar }
        modelo.entrar(servidor.url, "ana", "secreta")
        hasta({ "No entró: ${modelo.pantalla}" }) { modelo.pantalla == Pantalla.Catalogo }
    }

    private fun cargados(antes: Map<Tipo, EstadoLista> = emptyMap()) = Tipo.entries.all {
        lista(it)?.categorias?.isNotEmpty() == true && lista(it) !== antes[it]
    }
    private fun estado() = Tipo.entries.map { "$it=${lista(it)?.let { l -> "${l.elementos.size}/${l.categorias.size}" } ?: modelo.listas[it]}" }.toString()

    private fun renovar(): Renovacion? {
        modelo.actualizarCatalogo()
        hasta({ "Sigue actualizando: ${estado()}" }) { modelo.renovacion != Renovacion.EN_CURSO }
        return modelo.renovacion
    }

    @Test fun `tres catalogos a la vez no se borran entre si`() {
        entrar()
        repeat(8) { vuelta ->
            val antes = modelo.listas
            Tipo.entries.forEach(modelo::cargar)
            hasta({ "Vuelta $vuelta: ${estado()}" }) { cargados(antes) }
        }
    }

    @Test fun `actualizar trae lo nuevo sin vaciar lo que ya se veia`() {
        entrar()
        Tipo.entries.forEach(modelo::asegurar)
        hasta(::estado) { cargados() }
        val canales = lista(Tipo.VIVO)!!.elementos
        val responder = servidor.responder
        var vacias = 0
        servidor.responder = { ruta ->
            if (modelo.listas.size < 3 || modelo.listas.values.any { it !is EstadoLista.Lista }) vacias++
            if (ruta.endsWith("action=get_live_streams")) 200 to """[{"num":900,"name":"Canal Estreno","stream_id":900,"category_id":"1"}]"""
            else responder(ruta)
        }
        assertEquals(Renovacion.LISTA, renovar())
        assertEquals(listOf("Canal Estreno"), lista(Tipo.VIVO)!!.elementos.map { it.nombre })
        assertEquals("Nunca dejó una sección vacía", 0, vacias)
        assertTrue(canales.size > 1)
        modelo.olvidarRenovacion()
        assertNull(modelo.renovacion)
    }

    @Test fun `si falla al actualizar se queda lo que habia`() {
        entrar()
        Tipo.entries.forEach(modelo::asegurar)
        hasta(::estado) { cargados() }
        val antes = modelo.listas
        val responder = servidor.responder
        servidor.responder = { ruta ->
            when {
                ruta.endsWith("action=get_vod_streams") -> 500 to ""
                ruta.endsWith("action=get_series") -> 200 to """[{"name":"Serie Estreno","series_id":901}]"""
                else -> responder(ruta)
            }
        }
        assertEquals(Renovacion.FALLO, renovar())
        assertSame(antes[Tipo.PELICULA], modelo.listas[Tipo.PELICULA])
        assertEquals("Lo demás sí se actualiza", listOf("Serie Estreno"), lista(Tipo.SERIE)!!.elementos.map { it.nombre })
        // Sin nombres nuevos se conservan los de antes, en vez de «Categoría 12».
        val nombres = lista(Tipo.VIVO)!!.categorias.map { it.nombre }
        servidor.responder = { ruta -> if ("categories" in ruta) 500 to "" else responder(ruta) }
        assertEquals(Renovacion.LISTA, renovar())
        assertEquals(nombres, lista(Tipo.VIVO)!!.categorias.map { it.nombre })
    }

    @Test fun `salir a media actualizacion no deja nada de la cuenta`() {
        entrar()
        modelo.actualizarCatalogo()
        modelo.salir()
        repeat(40) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertNull(modelo.renovacion)
        assertTrue(modelo.listas.isEmpty())
    }
}
