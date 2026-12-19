package tv.kumikitv.app

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.After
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

    @Test fun `tres catalogos a la vez no se borran entre si`() {
        val modelo = Modelo(ApplicationProvider.getApplicationContext<Application>())
        fun lista(tipo: Tipo) = modelo.listas[tipo] as? EstadoLista.Lista
        hasta({ "No pidió entrar: ${modelo.pantalla}" }) { modelo.pantalla is Pantalla.Entrar }
        modelo.entrar(servidor.url, "ana", "secreta")
        hasta({ "No entró: ${modelo.pantalla}" }) { modelo.pantalla == Pantalla.Catalogo }
        repeat(8) { vuelta ->
            Tipo.entries.forEach { modelo.cargar(it, forzar = true) }
            hasta({ "Vuelta $vuelta: " + Tipo.entries.map { "$it=${lista(it)?.let { l -> "${l.elementos.size}/${l.categorias.size}" } ?: modelo.listas[it]}" } }) {
                Tipo.entries.all { lista(it)?.categorias?.isNotEmpty() == true }
            }
        }
    }
}
