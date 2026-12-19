package tv.kumikitv.app

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration

/** ¿Es una tele o una caja de TV? Ahí se usa el control remoto y cambia toda la interfaz (ver `ui/tele`). */
fun esTele(contexto: Context): Boolean {
    val modo = contexto.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
    return modo == Configuration.UI_MODE_TYPE_TELEVISION ||
        contexto.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
        contexto.packageManager.hasSystemFeature("amazon.hardware.fire_tv")
}
