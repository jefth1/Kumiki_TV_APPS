package tv.kumikitv.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.kumikitv.app.EstadoLista
import tv.kumikitv.app.Modelo
import tv.kumikitv.app.datos.Elemento
import tv.kumikitv.app.datos.Tipo
import java.text.NumberFormat
import java.util.Locale

private val Tipo.titulo get() = when (this) {
    Tipo.VIVO -> "TV en vivo"
    Tipo.PELICULA -> "Películas"
    Tipo.SERIE -> "Series"
}

internal val Tipo.icono get() = when (this) {
    Tipo.VIVO -> Simbolo.Tv
    Tipo.PELICULA -> Simbolo.Cine
    Tipo.SERIE -> Simbolo.Series
}

private val Tipo.pista get() = when (this) {
    Tipo.VIVO -> "Buscar canal"
    Tipo.PELICULA -> "Buscar película"
    Tipo.SERIE -> "Buscar serie"
}

@Composable
internal fun Catalogo(modelo: Modelo) {
    val tipo = modelo.tipo
    val foco = LocalFocusManager.current
    val posiciones = rememberSaveableStateHolder()
    var busqueda by rememberSaveable(tipo) { mutableStateOf("") }
    val seleccion = remember { mutableStateMapOf<Tipo, String>() }
    val listaActual = modelo.listas[tipo] as? EstadoLista.Lista
    val elegida = listaActual?.categorias?.firstOrNull { it.id == seleccion[tipo] }
    var mostrarCategorias by remember { mutableStateOf(false) }
    var serie by remember { mutableStateOf<Elemento?>(null) }
    var cuenta by rememberSaveable { mutableStateOf(false) }
    // Mientras se desliza la lista, las colas de los gatos se detienen: todo el dibujo va para la lista.
    var desplazando by remember { mutableStateOf(false) }
    BackHandler(busqueda.isNotEmpty()) { busqueda = ""; foco.clearFocus() }

    BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
        val compacto = maxHeight < 540.dp || WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
        Column(Modifier.fillMaxSize()) {
            AnimatedVisibility(!compacto, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                CompositionLocalProvider(LocalAnimar provides (LocalAnimar.current && !desplazando)) {
                    Cabecera(tipo, elegida?.elementos?.size ?: listaActual?.elementos?.size) { cuenta = true }
                }
            }
            if (compacto) Spacer(Modifier.statusBarsPadding())
            Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                modelo.aviso?.let { aviso ->
                    Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(aviso, Modifier.weight(1f), Tinta.aviso, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = modelo::cerrarAviso) { Text("Entendido") }
                    }
                }
                Row(Modifier.padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Buscador(tipo.pista, busqueda, { busqueda = it }, Modifier.weight(1f))
                    if (!listaActual?.categorias.isNullOrEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        BotonCategorias(elegida, compacto) {
                            foco.clearFocus()
                            mostrarCategorias = true
                        }
                    }
                    if (compacto) BotonCuenta { cuenta = true }
                }
                AnimatedContent(tipo, Modifier.fillMaxSize(), transitionSpec = {
                    val signo = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (slideInHorizontally(tween(320)) { signo * it / 6 } + fadeIn(tween(260, 60)))
                        .togetherWith(slideOutHorizontally(tween(190)) { -signo * it / 7 } + fadeOut(tween(150)))
                }, label = "Cambiar sección") { seccion ->
                    posiciones.SaveableStateProvider(seccion.name) {
                        when (val lista = modelo.listas[seccion]) {
                            null, EstadoLista.Cargando -> Cargando(seccion)
                            is EstadoLista.Error -> Centro {
                                Mensaje(lista.mensaje, "Reintentar") { modelo.cargar(seccion) }
                            }
                            is EstadoLista.Lista -> {
                                val filtro = lista.categorias.firstOrNull { it.id == seleccion[seccion] }
                                key(filtro?.id) {
                                    Resultados(seccion, filtro?.elementos ?: lista.elementos, busqueda,
                                        alDesplazar = { desplazando = it }) {
                                        foco.clearFocus()
                                        if (it.tipo == Tipo.SERIE) serie = it else modelo.ver(it)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            val r = modelo.reproduccion
            AnimatedVisibility(r.enTv != null && modelo.viendo == null && r.actual != null,
                enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                BarraTv(modelo)
            }
            Navegacion(tipo) {
                foco.clearFocus()
                if (it != tipo) modelo.elegir(it)
            }
        }
    }
    if (mostrarCategorias && listaActual != null) {
        PanelCategorias(listaActual, elegida, cerrar = { mostrarCategorias = false }) { categoria ->
            if (categoria == null) seleccion.remove(tipo) else seleccion[tipo] = categoria.id
            mostrarCategorias = false
        }
    }
    if (cuenta) Perfil(modelo) { cuenta = false }
    serie?.let { FichaSerie(it, modelo) { serie = null } }
}

/** Lo que va en la TV mientras se recorre el catálogo: tocarla vuelve al video. */
@Composable
private fun BarraTv(modelo: Modelo) {
    val r = modelo.reproduccion
    val actual = r.actual ?: return
    Column(Modifier.background(Tinta.superficie)) {
        HorizontalDivider(color = Tinta.lila.copy(.35f))
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = "Abrir el video", onClick = modelo::volverAlVideo)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(40.dp).background(Tinta.lila.copy(.17f), CircleShape), Alignment.Center) {
                Icono(Simbolo.Transmitir, Modifier.size(21.dp), Tinta.lila)
            }
            Column(Modifier.weight(1f)) {
                Text(actual.tituloCompleto, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text("Viendo en ${r.enTv}", color = Tinta.lila, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            IconButton(onClick = r::alternarPausa,
                modifier = Modifier.semantics { contentDescription = if (r.reproduciendo) "Pausar" else "Reanudar" }) {
                Icono(if (r.reproduciendo) Simbolo.Pausa else Simbolo.Play, Modifier.size(20.dp))
            }
            if (r.haySiguiente) IconButton(onClick = r::siguiente,
                modifier = Modifier.semantics { contentDescription = "Siguiente capítulo" }) {
                Icono(Simbolo.Siguiente, Modifier.size(19.dp))
            }
            IconButton(onClick = r::detener, modifier = Modifier.semantics { contentDescription = "Dejar de transmitir" }) {
                Icono(Simbolo.Cerrar, Modifier.size(19.dp), Tinta.suave)
            }
        }
    }
}

@Composable
private fun BotonCuenta(alAbrir: () -> Unit) {
    IconButton(onClick = alAbrir, modifier = Modifier.semantics { contentDescription = "Tu cuenta" }) {
        Box(Modifier.size(38.dp).background(Tinta.superficie.copy(.76f), CircleShape)
            .border(1.dp, Tinta.papel.copy(.24f), CircleShape), Alignment.Center) {
            Icono(Simbolo.Cuenta, Modifier.size(22.dp))
        }
    }
}

@Composable
private fun Cabecera(tipo: Tipo, cantidad: Int?, alAbrir: () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        Noche(Modifier.matchParentSize(), cabecera = true)
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(start = 20.dp, end = 14.dp, top = 5.dp, bottom = 8.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Marca()
                BotonCuenta(alAbrir)
            }
            Spacer(Modifier.height(37.dp))
            AnimatedContent(tipo, transitionSpec = {
                (fadeIn(tween(250, 80)) + slideInVertically { it / 4 }).togetherWith(fadeOut(tween(140)))
            }, label = "Título") {
                Text(it.titulo, style = MaterialTheme.typography.headlineMedium, fontSize = 32.sp, lineHeight = 39.sp)
            }
            Row(Modifier.heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                if (cantidad != null) {
                    val unidad = when (tipo) {
                        Tipo.VIVO -> if (cantidad == 1) "canal" else "canales"
                        Tipo.PELICULA -> if (cantidad == 1) "película" else "películas"
                        Tipo.SERIE -> if (cantidad == 1) "serie" else "series"
                    }
                    val numero = remember(cantidad) { NumberFormat.getIntegerInstance(Locale.US).format(cantidad) }
                    if (tipo == Tipo.VIVO) Box(Modifier.size(7.dp).background(Tinta.aviso, CircleShape))
                    Text("$numero $unidad", color = Tinta.suave, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
internal fun Buscador(pista: String, valor: String, cambiar: (String) -> Unit, modifier: Modifier) {
    val foco = LocalFocusManager.current
    BasicTextField(
        valor, cambiar, modifier.clip(MaterialTheme.shapes.medium)
            .background(Tinta.superficie).border(1.dp, Tinta.filete, MaterialTheme.shapes.medium),
        singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = Tinta.papel),
        cursorBrush = SolidColor(Tinta.lila),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { foco.clearFocus() }),
    ) { campo ->
        Row(Modifier.heightIn(min = 48.dp).padding(start = 14.dp, end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icono(Simbolo.Buscar, Modifier.size(22.dp), Tinta.suave)
            Box(Modifier.weight(1f)) {
                if (valor.isEmpty()) Text(pista, color = Tinta.suave)
                campo()
            }
            if (valor.isNotEmpty()) TextButton(onClick = { cambiar("") }) { Text("Borrar") }
        }
    }
}

@Composable
private fun Navegacion(actual: Tipo, elegir: (Tipo) -> Unit) {
    Column(Modifier.background(Tinta.superficie).navigationBarsPadding()) {
        HorizontalDivider(color = Tinta.filete.copy(.65f))
        Row(Modifier.selectableGroup().fillMaxWidth().padding(horizontal = 8.dp)) {
            Tipo.entries.forEach { tipo ->
                val activo = tipo == actual
                val tono by animateColorAsState(if (activo) Tinta.lila else Tinta.suave, label = "Pestaña")
                Column(Modifier.weight(1f).clip(MaterialTheme.shapes.medium)
                    .selectable(activo, role = Role.Tab, onClick = { elegir(tipo) })
                    .padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(58.dp, 32.dp), Alignment.Center) {
                        androidx.compose.animation.AnimatedVisibility(
                            activo, enter = expandHorizontally(expandFrom = Alignment.CenterHorizontally) + fadeIn(),
                            exit = shrinkHorizontally(shrinkTowards = Alignment.CenterHorizontally) + fadeOut(),
                        ) { Box(Modifier.size(58.dp, 32.dp).background(Tinta.lila.copy(.17f), CircleShape)) }
                        Icono(tipo.icono, Modifier.size(23.dp), tono)
                    }
                    Text(tipo.titulo, color = tono, style = MaterialTheme.typography.labelMedium,
                        fontSize = 13.sp, fontWeight = if (activo) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}
