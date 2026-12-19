package tv.kumikitv.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.kumikitv.app.Modelo
import tv.kumikitv.app.datos.Cuenta
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val mexico = Locale.forLanguageTag("es-MX")

private fun fecha(segundos: Long, conHora: Boolean = false): String =
    SimpleDateFormat(if (conHora) "d 'de' MMMM 'de' yyyy, h:mm a" else "d 'de' MMMM 'de' yyyy", mexico)
        .format(Date(segundos * 1000))

/** Perfil: datos del servicio, días que le quedan a la cuenta y versión de la app. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Perfil(modelo: Modelo, cerrar: () -> Unit) {
    LaunchedEffect(Unit) { modelo.actualizarCuenta() }
    var confirmar by remember { mutableStateOf(false) }
    val cuenta = modelo.cuenta
    val desplazamiento = rememberScrollState()
    LaunchedEffect(confirmar) {
        if (confirmar) desplazamiento.scrollTo(desplazamiento.maxValue)
    }
    ModalBottomSheet(
        onDismissRequest = cerrar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Tinta.superficie, dragHandle = null,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(desplazamiento)
                .padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(52.dp).background(Tinta.realce, CircleShape)
                    .border(1.dp, Tinta.papel.copy(.24f), CircleShape), Alignment.Center) {
                    Icono(Simbolo.Cuenta, Modifier.size(26.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(cuenta?.usuario?.ifBlank { null } ?: "Tu cuenta", style = MaterialTheme.typography.titleLarge,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (cuenta != null) Estado(cuenta)
                }
                IconButton(onClick = cerrar, modifier = Modifier.semantics { contentDescription = "Cerrar perfil" }) {
                    Icono(Simbolo.Cerrar, Modifier.size(22.dp))
                }
            }

            if (cuenta != null) Vigencia(cuenta)

            Surface(onClick = { cerrar(); modelo.entrarEnTele() }, shape = MaterialTheme.shapes.medium,
                color = Tinta.realce, modifier = Modifier.fillMaxWidth().semantics { role = Role.Button }) {
                Row(Modifier.heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Icono(Simbolo.Tv, Modifier.size(26.dp), Tinta.lila)
                    Column(Modifier.weight(1f)) {
                        Text("Entrar en una tele", style = MaterialTheme.typography.titleMedium, color = Tinta.papel)
                        Text("Usa tu cuenta del celular.", color = Tinta.suave,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    Icono(Simbolo.Adelante, Modifier.size(20.dp), Tinta.lila)
                }
            }

            Seccion("Servicio") {
                if (cuenta == null) {
                    Text("Todavía no hay datos de la cuenta.", color = Tinta.suave)
                } else {
                    val max = cuenta.conexionesMax
                    if (max != null) {
                        val activas = cuenta.conexionesActivas ?: 0
                        Dato("Pantallas al mismo tiempo",
                            "$activas de $max en uso")
                    }
                    cuenta.vence?.let { Dato("Vencimiento", fecha(it, conHora = true)) }
                    cuenta.creada?.let { Dato("Cuenta activada", fecha(it)) }
                    Dato("Tipo de cuenta", if (cuenta.prueba) "De prueba" else "Normal")
                    Dato("Conexión con el servidor",
                        if (modelo.proveedor?.credenciales?.sinCifrar == true) "Sin protección" else "Protegida")
                }
                AnimatedContent(
                    when {
                        modelo.actualizandoCuenta -> "Actualizando…"
                        modelo.errorCuenta != null -> modelo.errorCuenta!!
                        else -> ""
                    },
                    transitionSpec = { fadeIn(tween(160)).togetherWith(fadeOut(tween(120))) }, label = "Estado",
                ) { texto ->
                    if (texto.isNotEmpty()) Text(texto, Modifier.padding(top = 4.dp),
                        color = if (modelo.errorCuenta != null) Tinta.aviso else Tinta.suave,
                        style = MaterialTheme.typography.bodySmall)
                }
                AlDia(modelo)
            }

            Seccion("Aplicación") {
                val (numero, prueba) = modelo.version.split("-", limit = 2).let { it[0] to (it.size > 1) }
                Dato("Versión", if (prueba) "$numero (prueba)" else numero.ifEmpty { "—" })
                if (modelo.actualizador.nueva != null) {
                    HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Tinta.filete)
                    AvisoVersion(modelo.actualizador, enPerfil = true)
                }
                Text(
                    "El audio usa FFmpeg (ffmpeg.org) bajo licencia LGPL 2.1, y Media3 bajo licencia Apache 2.0.",
                    Modifier.padding(top = 10.dp), color = Tinta.suave, style = MaterialTheme.typography.bodySmall,
                )
            }

            if (confirmar) {
                Column(
                    Modifier.fillMaxWidth().background(Tinta.realce, MaterialTheme.shapes.medium).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Si cierras la sesión, tendrás que volver a ingresar los datos de tu cuenta.",
                        style = MaterialTheme.typography.bodyLarge)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { cerrar(); modelo.salir() }, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.buttonColors(Tinta.error, Tinta.fondo)) { Text("Cerrar sesión") }
                        OutlinedButton(onClick = { confirmar = false }, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = MaterialTheme.shapes.medium) { Text("Cancelar") }
                    }
                }
            } else {
                TextButton(onClick = { confirmar = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Cerrar sesión", color = Tinta.error)
                }
            }
        }
    }
}

@Composable
private fun Estado(cuenta: Cuenta) {
    val activa = cuenta.estadoLegible == "Activa" || cuenta.estadoLegible == "De prueba"
    val tono = if (activa) Tinta.lila else Tinta.error
    Row(Modifier.clip(CircleShape).background(tono.copy(.14f)).padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(7.dp).background(tono, CircleShape))
        Text(cuenta.estadoLegible, color = tono, style = MaterialTheme.typography.labelMedium)
    }
}

/** El dato que más importa al cliente: cuántos días le quedan. */
@Composable
private fun Vigencia(cuenta: Cuenta) {
    val dias = cuenta.diasRestantes()
    val vencida = cuenta.vence != null && cuenta.vence * 1000 <= System.currentTimeMillis()
    val tono = when {
        vencida -> Tinta.error
        dias != null && dias <= 5 -> Tinta.aviso
        else -> Tinta.lila
    }
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .background(tono.copy(.10f)).border(1.dp, tono.copy(.30f), MaterialTheme.shapes.medium)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (dias != null && !vencida) {
            Text(dias.coerceAtLeast(0).toString(), color = tono, fontFamily = Geist, fontWeight = FontWeight.Bold,
                fontSize = 46.sp, lineHeight = 48.sp, letterSpacing = (-1.5).sp)
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                when {
                    vencida -> "Tu cuenta ya venció"
                    dias == null -> "Sin fecha de vencimiento"
                    dias <= 0 -> "Vence hoy"
                    dias == 1 -> "día restante"
                    else -> "días restantes"
                },
                color = Tinta.papel, style = MaterialTheme.typography.titleMedium,
            )
            Text(
                when {
                    cuenta.vence == null -> "No hay fecha de vencimiento."
                    vencida -> "Venció el ${fecha(cuenta.vence)}. Escribe a quien te la activó para renovarla."
                    else -> "Hasta el ${fecha(cuenta.vence)}"
                },
                color = Tinta.suave, style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun Seccion(titulo: String, contenido: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(titulo.uppercase(mexico), Modifier.padding(bottom = 6.dp), color = Tinta.lila,
            fontFamily = GeistMono, style = MaterialTheme.typography.labelMedium, letterSpacing = 1.sp)
        Column(Modifier.fillMaxWidth().background(Tinta.realce.copy(.6f), MaterialTheme.shapes.medium)
            .padding(horizontal = 16.dp, vertical = 6.dp), content = contenido)
    }
}

@Composable
private fun Dato(nombre: String, valor: String) {
    if (LocalConfiguration.current.screenWidthDp < 380 * LocalDensity.current.fontScale) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Text(nombre, color = Tinta.suave, style = MaterialTheme.typography.bodyMedium)
            Text(valor, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
        return
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(nombre, Modifier.weight(1f), color = Tinta.suave, style = MaterialTheme.typography.bodyMedium)
        Text(valor, color = Tinta.papel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}
