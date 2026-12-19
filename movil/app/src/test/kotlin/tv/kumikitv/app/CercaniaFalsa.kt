package tv.kumikitv.app

import java.io.Closeable

/** La red de la casa, sin red: las teles «cerca» son las que diga la prueba. */
internal class CercaniaFalsa : Cercania {
    /** Donde espera la tele de esta prueba, mientras espera. */
    @Volatile var puerto: Int? = null
    private var alHallar: ((String, Int) -> Unit)? = null

    override fun anunciar(puerto: Int): Closeable {
        this.puerto = puerto
        return Closeable { this.puerto = null }
    }

    override fun buscar(alHallar: (String, Int) -> Unit): Closeable {
        this.alHallar = alHallar
        return Closeable { this.alHallar = null }
    }

    val buscando get() = alHallar != null
    fun aparece(puerto: Int) = alHallar!!("127.0.0.1", puerto)
}
