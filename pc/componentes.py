"""Componentes GTK reutilizables para kumikiTV."""
from datetime import datetime
import math
import cairo
from gi.repository import Gtk, Gdk, GdkPixbuf, Pango, GLib
from carteles import Cartel, CartelProporcional
from util import (formatear_tiempo, porcentaje, rating as rating_de,
                  duracion_legible, duracion_desde_texto, limpiar_titulo_episodio,
                  anio_de, titulo_visible)


def caja(vertical=False, gap=0, clase=None, margen=0):
    widget = Gtk.Box(
        orientation=Gtk.Orientation.VERTICAL if vertical else Gtk.Orientation.HORIZONTAL,
        spacing=gap,
    )
    if clase:
        for nombre in clase.split():
            widget.get_style_context().add_class(nombre)
    if margen:
        widget.set_margin_start(margen)
        widget.set_margin_end(margen)
        widget.set_margin_top(margen)
        widget.set_margin_bottom(margen)
    return widget


def meter(padre, hijo, expandir=False, relleno=True):
    padre.pack_start(hijo, expandir, relleno, 0)
    return hijo


def etiqueta(padre, texto="", clase=None, wrap=False, lineas=None, xalign=0,
             tooltip=None, max_chars=None):
    widget = Gtk.Label(label=str(texto if texto is not None else ""))
    widget.set_xalign(xalign)
    widget.set_yalign(0.5)
    widget.set_use_markup(False)
    if clase:
        for nombre in clase.split():
            widget.get_style_context().add_class(nombre)
    if wrap:
        widget.set_line_wrap(True)
        widget.set_line_wrap_mode(Pango.WrapMode.WORD_CHAR)
        if lineas:
            widget.set_lines(lineas)
            widget.set_ellipsize(Pango.EllipsizeMode.END)
        if max_chars:
            widget.set_max_width_chars(max_chars)
    else:
        widget.set_ellipsize(Pango.EllipsizeMode.END)
        widget.set_single_line_mode(True)
    if tooltip:
        widget.set_tooltip_text(tooltip)
    if padre is not None:
        meter(padre, widget)
    return widget


def icono(nombre, tam=16):
    tema = Gtk.IconTheme.get_default()
    if tema and not tema.has_icon(nombre):
        nombre = "image-missing-symbolic"
    widget = Gtk.Image.new_from_icon_name(nombre, Gtk.IconSize.BUTTON)
    widget.set_pixel_size(tam)
    return widget


def boton(padre, texto="", fn=None, clase="secondary", icono_nombre=None,
          tooltip=None, ancho=None, recortar=True):
    widget = Gtk.Button()
    widget.set_relief(Gtk.ReliefStyle.NONE)
    widget.set_can_focus(True)
    if clase:
        for nombre in clase.split():
            widget.get_style_context().add_class(nombre)
    contenido = caja(False, 7)
    if icono_nombre:
        contenido.pack_start(icono(icono_nombre, 15), False, False, 0)
    if texto:
        texto_widget = etiqueta(contenido, texto, None, xalign=0.5)
        if not recortar:
            texto_widget.set_ellipsize(Pango.EllipsizeMode.NONE)
    widget.add(contenido)
    if fn:
        widget.connect("clicked", lambda _: fn())
    if tooltip:
        widget.set_tooltip_text(tooltip)
    if ancho:
        widget.set_size_request(ancho, -1)
    if padre is not None:
        meter(padre, widget)
    return widget


def actualizar_boton(widget, texto=None, icono_nombre=None):
    """Cambia el texto o el ícono de un botón hecho con boton()."""
    contenido = widget.get_child()
    for hijo in contenido.get_children() if contenido else []:
        if texto is not None and isinstance(hijo, Gtk.Label):
            hijo.set_text(texto)
        elif icono_nombre and isinstance(hijo, Gtk.Image):
            tema = Gtk.IconTheme.get_default()
            if tema and not tema.has_icon(icono_nombre):
                icono_nombre = "image-missing-symbolic"
            hijo.set_from_icon_name(icono_nombre, Gtk.IconSize.BUTTON)
            hijo.set_pixel_size(15)


def boton_icono(padre, nombre, fn=None, tooltip=None, clase="icon", tam=16):
    widget = Gtk.Button()
    widget.set_relief(Gtk.ReliefStyle.NONE)
    widget.set_can_focus(True)
    widget.get_style_context().add_class("icon")
    if clase and clase != "icon":
        for extra in clase.split():
            widget.get_style_context().add_class(extra)
    widget.add(icono(nombre, tam))
    if fn:
        widget.connect("clicked", lambda _: fn())
    if tooltip:
        widget.set_tooltip_text(tooltip)
    if padre is not None:
        meter(padre, widget)
    return widget


def separador(padre, margen=0):
    widget = Gtk.Box()
    widget.get_style_context().add_class("divider")
    widget.set_size_request(-1, 1)
    if margen:
        widget.set_margin_top(margen)
        widget.set_margin_bottom(margen)
    if padre is not None:
        meter(padre, widget)
    return widget


def campo(padre, placeholder="", texto="", password=False, icono_nombre=None,
          proposito=None):
    widget = Gtk.Entry()
    widget.get_style_context().add_class("field")
    widget.set_placeholder_text(placeholder)
    widget.set_text(texto or "")
    widget.set_visibility(not password)
    widget.set_input_purpose(proposito or Gtk.InputPurpose.FREE_FORM)
    widget.set_size_request(-1, 42)
    if icono_nombre:
        widget.set_icon_from_icon_name(Gtk.EntryIconPosition.SECONDARY, icono_nombre)
    if padre is not None:
        meter(padre, widget)
    return widget


def check(padre, texto, activo=True):
    widget = Gtk.CheckButton.new_with_label(texto)
    widget.set_active(activo)
    widget.set_can_focus(True)
    if padre is not None:
        meter(padre, widget)
    return widget


def combo(padre, opciones, activo=0, on_change=None, ancho=None):
    widget = Gtk.ComboBoxText()
    for opcion in opciones:
        widget.append_text(opcion)
    widget.set_active(max(0, min(activo, len(opciones) - 1)))
    if on_change:
        widget.connect("changed", lambda _w: on_change(widget.get_active()))
    if ancho:
        widget.set_size_request(ancho, -1)
    if padre is not None:
        meter(padre, widget)
    return widget


def pill(padre, texto, clase=""):
    widget = Gtk.Label(label=str(texto))
    widget.set_xalign(0)
    widget.get_style_context().add_class("pill")
    if clase:
        for nombre in clase.split():
            widget.get_style_context().add_class(nombre)
    if padre is not None:
        widget.set_halign(Gtk.Align.START)
        meter(padre, widget)
    return widget


def eyebrow(padre, texto):
    return etiqueta(padre, texto, "eyebrow")


def seccion(padre, titulo, extra=None):
    fila = caja(False, 10)
    etiqueta(fila, titulo, "section")
    if extra is not None:
        meter(fila, extra, True)
    if padre is not None:
        meter(padre, fila)
    return fila


def progreso(padre, fraccion=0.0, alto=4):
    widget = Gtk.ProgressBar()
    widget.set_fraction(max(0.0, min(1.0, float(fraccion or 0))))
    widget.set_show_text(False)
    widget.set_size_request(-1, alto)
    if padre is not None:
        meter(padre, widget)
    return widget


def avatar(nombre, tam=52):
    inicial = (str(nombre or "?").strip()[:1] or "?").upper()
    widget = Gtk.Label(label=inicial)
    widget.get_style_context().add_class("avatar")
    if tam >= 44:
        widget.get_style_context().add_class("avatar-lg")
    widget.set_xalign(0.5)
    widget.set_yalign(0.5)
    widget.set_size_request(tam, tam)
    # Sin esto, una caja horizontal lo estira en alto y el círculo se vuelve óvalo.
    widget.set_valign(Gtk.Align.CENTER)
    widget.set_halign(Gtk.Align.CENTER)
    return widget


def _badge_calidad(nombre):
    texto = str(nombre or "").lower()
    if "4k" in texto or "uhd" in texto:
        return "4K"
    if re_hd(texto):
        return "HD"
    return None


def re_hd(texto):
    return " hd" in texto or texto.endswith("hd") or "(hd)" in texto


def _meta_pelicula(row):
    partes = []
    anio = anio_de(row)
    if anio.isdigit():
        partes.append(anio)
    nota = rating_de(row)
    if nota:
        partes.append(f"★ {nota:.1f}")
    return "  ·  ".join(partes) or "Película"


def _meta_serie(row):
    partes = []
    anio = anio_de(row)
    if anio.isdigit():
        partes.append(anio)
    nota = rating_de(row)
    if nota:
        partes.append(f"★ {nota:.1f}")
    return "  ·  ".join(partes) or "Serie"


def _portada(row):
    return row.get("cover") or row.get("stream_icon") or row.get("movie_image")


class TarjetaPoster(Gtk.Button):
    def __init__(self, kind, row, on_open):
        super().__init__()
        self.row = row
        self.kind = kind
        self.get_style_context().add_class("poster-card")
        self.set_relief(Gtk.ReliefStyle.NONE)
        self.set_tooltip_text(str(row.get("name") or ""))
        self.connect("clicked", lambda _w: on_open(kind, row))

        columna = caja(True, 7)
        self.add(columna)
        capa = Gtk.Overlay()
        # Proporción 2:3 fija: el cartel se ve entero en cualquier ancho.
        poster = CartelProporcional(_portada(row), proporcion=1.5, ancho_min=150,
                                    radius=12, max_px=420)
        capa.add(poster)

        badge = _badge_calidad(row.get("name"))
        if badge:
            caja_badge = caja(False, 0)
            caja_badge.set_halign(Gtk.Align.START)
            caja_badge.set_valign(Gtk.Align.START)
            caja_badge.set_margin_start(8)
            caja_badge.set_margin_top(8)
            etiqueta(caja_badge, badge, "badge-overlay")
            capa.add_overlay(caja_badge)

        play = caja(False, 0, "play-badge hover-only")
        play.set_halign(Gtk.Align.END)
        play.set_valign(Gtk.Align.END)
        play.set_margin_end(8)
        play.set_margin_bottom(8)
        play.set_size_request(28, 28)
        play.pack_start(icono("media-playback-start-symbolic", 12), True, True, 0)
        capa.add_overlay(play)

        meter(columna, capa)
        # max_chars limita el ancho natural: así caben más columnas por fila.
        etiqueta(columna, titulo_visible(row, "Sin título"), "poster-title",
                 wrap=True, lineas=2, max_chars=16)
        meta = _meta_pelicula(row) if kind == "movie" else _meta_serie(row)
        etiqueta(columna, meta, "poster-meta")


class TarjetaAncha(Gtk.Button):
    def __init__(self, item, on_open):
        super().__init__()
        self.item = item
        self.get_style_context().add_class("wide-card")
        self.set_relief(Gtk.ReliefStyle.NONE)
        row = item["row"]
        self.set_tooltip_text(row.get("name") or "")
        self.connect("clicked", lambda _w: on_open(item))

        columna = caja(True, 0)
        self.add(columna)
        capa = Gtk.Overlay()
        fondo = item.get("fondo")
        capa.add(Cartel(fondo, height=138, radius=12, fit="cover", max_px=900))

        play = caja(False, 0, "play-badge hover-only")
        play.set_halign(Gtk.Align.END)
        play.set_valign(Gtk.Align.END)
        play.set_margin_end(10)
        play.set_margin_bottom(10)
        play.set_size_request(32, 32)
        play.pack_start(icono("media-playback-start-symbolic", 13), True, True, 0)
        capa.add_overlay(play)
        meter(columna, capa)

        texto = caja(True, 4, margen=12)
        etiqueta(texto, item.get("titulo") or row.get("name") or "", "section-sm")
        etiqueta(texto, item.get("meta") or "", "dim")
        if item.get("fraccion") is not None:
            progreso(texto, item["fraccion"], 4)
        if item.get("restante"):
            etiqueta(texto, item["restante"], "tiny")
        meter(columna, texto)


class TarjetaLive(Gtk.Button):
    """Canal en vivo. Toda la tarjeta es el botón: el nombre usa todo el ancho."""

    def __init__(self, row, on_play, con_epg=True, subtitulo=None):
        super().__init__()
        self.row = row
        self.con_epg = con_epg
        self.get_style_context().add_class("live-card")
        self.set_relief(Gtk.ReliefStyle.NONE)
        self.set_size_request(220, -1)
        self.set_tooltip_text(row.get("name") or "")
        self.connect("clicked", lambda _w: on_play("live", row))

        columna = caja(True, 0)
        self.add(columna)
        cabecera = caja(False, 10, margen=12)
        logo = row.get("stream_icon")
        caja_logo = caja(False, 0, "logo-tile")
        caja_logo.set_size_request(44, 34)
        caja_logo.set_valign(Gtk.Align.START)
        if logo:
            caja_logo.add(Cartel(logo, height=34, radius=6, fit="contain", max_px=120,
                                 width=44))
        else:
            caja_logo.pack_start(icono("tv-symbolic", 17), True, True, 0)
        meter(cabecera, caja_logo)
        nombres = caja(True, 2)
        nombres.set_valign(Gtk.Align.CENTER)
        etiqueta(nombres, row.get("name") or "", "section-sm", wrap=True, lineas=2)
        if not con_epg and subtitulo:
            etiqueta(nombres, subtitulo, "dim")
        meter(cabecera, nombres, True)
        play = caja(False, 0, "play-badge hover-only")
        play.set_size_request(28, 28)
        play.set_valign(Gtk.Align.CENTER)
        play.pack_start(icono("media-playback-start-symbolic", 12), True, True, 0)
        meter(cabecera, play)
        meter(columna, cabecera)

        if not con_epg:
            return
        cuerpo = caja(True, 4, margen=12)
        cuerpo.set_margin_top(0)
        self.programa = etiqueta(cuerpo, "Consultando guía…", "muted", wrap=True, lineas=2)
        self.horario = etiqueta(cuerpo, "", "tiny")
        self.barra = progreso(cuerpo, 0.0, 4)
        self.horario.set_no_show_all(True)
        self.barra.set_no_show_all(True)
        meter(columna, cuerpo)

    def mostrar_epg(self, actual, siguiente):
        if not self.con_epg:
            return
        if actual:
            self.programa.set_text(actual.get("title") or "Programación sin título")
            self.horario.set_text(
                "Ahora  ·  "
                + datetime.fromtimestamp(actual["start"]).strftime("%H:%M")
                + " a "
                + datetime.fromtimestamp(actual["end"]).strftime("%H:%M"))
            self.barra.set_fraction(actual.get("progress") or 0.0)
            self.horario.show()
            self.barra.show()
        elif siguiente:
            self.programa.set_text(siguiente.get("title") or "Próximo programa")
            self.horario.set_text(
                "A las " + datetime.fromtimestamp(siguiente["start"]).strftime("%H:%M"))
            self.horario.show()
            self.barra.hide()
        else:
            self.programa.set_text("Sin guía de programación")
            self.horario.hide()
            self.barra.hide()

    def mostrar_error(self):
        if not self.con_epg:
            return
        self.programa.set_text("Guía no disponible por ahora")
        self.horario.hide()
        self.barra.hide()


class FilaEpisodio(Gtk.Button):
    def __init__(self, episodio, serie, on_play, progreso_item=None):
        super().__init__()
        self.episodio = episodio
        self.get_style_context().add_class("episode-row")
        self.set_relief(Gtk.ReliefStyle.NONE)
        self.connect("clicked", lambda _w: on_play(episodio))

        info = episodio.get("info") or {}
        fila = caja(False, 12, margen=10)
        self.add(fila)
        imagen = info.get("movie_image") or serie.get("cover") or serie.get("stream_icon")
        miniatura = caja(False, 0)
        miniatura.set_size_request(124, 70)
        miniatura.add(Cartel(imagen, height=70, radius=8, fit="cover", max_px=300,
                                 width=124))
        meter(fila, miniatura)

        texto = caja(True, 3)
        texto.set_valign(Gtk.Align.CENTER)
        titulo_fila = caja(False, 8)
        numero = str(episodio.get("episode_num") or "").zfill(2)
        etiqueta(titulo_fila, numero, "eyebrow")
        etiqueta(titulo_fila, limpiar_titulo_episodio(
            episodio.get("title"), serie.get("name") or ""), "section-sm", wrap=True, lineas=1)
        meter(texto, titulo_fila)
        descripcion = str(info.get("plot") or "").strip()
        if descripcion:
            etiqueta(texto, descripcion, "dim", wrap=True, lineas=1)
        meter(fila, texto, True)

        derecha = caja(True, 4)
        derecha.set_valign(Gtk.Align.CENTER)
        segundos = 0
        try:
            segundos = int(float(info.get("duration_secs") or 0))
        except (TypeError, ValueError):
            segundos = 0
        if not segundos:
            segundos = duracion_desde_texto(info.get("duration"))
        etiqueta(derecha, duracion_legible(segundos), "dim", xalign=1)
        if progreso_item and progreso_item.get("seconds", 0) > 20:
            total = progreso_item.get("duration") or 0
            fraccion = (progreso_item["seconds"] / total) if total else 0
            barra = progreso(derecha, fraccion, 3)
            barra.set_size_request(96, 3)
            restante = max(0, int(total - progreso_item["seconds"])) if total else 0
            if restante:
                etiqueta(derecha, f"Quedan {duracion_legible(restante)}", "tiny", xalign=1)
        play = caja(False, 0, "play-badge")
        play.set_size_request(34, 34)
        play.pack_start(icono("media-playback-start-symbolic", 14), True, True, 0)
        meter(derecha, play)
        meter(fila, derecha)


def rejilla(minimo, maximo, fila=22, columna=16):
    """FlowBox de tarjetas. Enter sobre una celda enfocada activa su tarjeta."""
    flow = Gtk.FlowBox()
    flow.set_homogeneous(True)
    flow.set_selection_mode(Gtk.SelectionMode.NONE)
    flow.set_min_children_per_line(minimo)
    flow.set_max_children_per_line(maximo)
    flow.set_row_spacing(fila)
    flow.set_column_spacing(columna)
    flow.connect("child-activated",
                 lambda _f, celda: isinstance(celda.get_child(), Gtk.Button)
                 and celda.get_child().clicked())
    return flow


def estado_vacio(padre, icono_nombre, titulo, texto, accion_texto=None, accion=None,
                 accion_icono=None):
    contenedor = caja(True, 10)
    contenedor.set_halign(Gtk.Align.CENTER)
    contenedor.set_valign(Gtk.Align.CENTER)
    contenedor.set_margin_top(70)
    contenedor.set_margin_bottom(70)
    imagen = icono(icono_nombre, 34)
    imagen.get_style_context().add_class("empty-icon")
    contenedor.pack_start(imagen, False, False, 0)
    etiqueta(contenedor, titulo, "title-sm", xalign=0.5)
    texto_widget = etiqueta(contenedor, texto, "muted", wrap=True, xalign=0.5, max_chars=54)
    texto_widget.set_justify(Gtk.Justification.CENTER)
    if accion_texto and accion:
        accion_widget = boton(contenedor, accion_texto, accion, "secondary",
                              icono_nombre=accion_icono)
        accion_widget.set_halign(Gtk.Align.CENTER)
    if padre is not None:
        meter(padre, contenedor)
    return contenedor


def estado_error(padre, titulo, texto, reintentar=None, secundario=None,
                 secundario_texto=None):
    contenedor = caja(True, 10)
    contenedor.set_halign(Gtk.Align.CENTER)
    contenedor.set_valign(Gtk.Align.CENTER)
    contenedor.set_margin_top(60)
    contenedor.set_margin_bottom(60)
    imagen = icono("dialog-warning-symbolic", 34)
    imagen.get_style_context().add_class("error-icon")
    contenedor.pack_start(imagen, False, False, 0)
    etiqueta(contenedor, titulo, "title-sm", xalign=0.5)
    texto_widget = etiqueta(contenedor, texto, "muted", wrap=True, xalign=0.5, max_chars=60)
    texto_widget.set_justify(Gtk.Justification.CENTER)
    fila = caja(False, 8)
    if reintentar:
        boton(fila, "Reintentar", reintentar, "primary", icono_nombre="view-refresh-symbolic")
    if secundario and secundario_texto:
        boton(fila, secundario_texto, secundario, "ghost")
    contenedor.pack_start(fila, False, False, 0)
    if padre is not None:
        meter(padre, contenedor)
    return contenedor


def estado_cargando(padre, texto="Cargando catálogo…"):
    contenedor = caja(True, 12)
    contenedor.set_halign(Gtk.Align.CENTER)
    contenedor.set_valign(Gtk.Align.CENTER)
    contenedor.set_margin_top(80)
    contenedor.set_margin_bottom(80)
    spinner = Gtk.Spinner()
    spinner.set_size_request(28, 28)
    spinner.get_style_context().add_class("spinner")
    spinner.start()
    contenedor.pack_start(spinner, False, False, 0)
    etiqueta(contenedor, texto, "muted", xalign=0.5)
    if padre is not None:
        meter(padre, contenedor)
    return contenedor


def esqueleto_grid(padre, filas=2, columnas=6, alto=250):
    rejilla = Gtk.Grid()
    rejilla.set_row_spacing(18)
    rejilla.set_column_spacing(16)
    for fila in range(filas):
        for columna in range(columnas):
            celda = caja(True, 8)
            bloque = Gtk.Box()
            bloque.get_style_context().add_class("skeleton")
            bloque.set_size_request(150, alto)
            celda.pack_start(bloque, False, False, 0)
            linea = Gtk.Box()
            linea.get_style_context().add_class("skeleton-soft")
            linea.set_size_request(110, 10)
            celda.pack_start(linea, False, False, 0)
            rejilla.attach(celda, columna, fila, 1, 1)
    if padre is not None:
        meter(padre, rejilla)
    return rejilla


def menu_opciones(padre, texto, opciones, on_select, clase="secondary",
                  icono_nombre=None, activo=None):
    """Botón con un popover de opciones (categorías, pistas de audio/subtítulos)."""
    boton_menu = Gtk.MenuButton()
    boton_menu.set_relief(Gtk.ReliefStyle.NONE)
    boton_menu.get_style_context().add_class(clase)
    contenido = caja(False, 6)
    if icono_nombre:
        contenido.pack_start(icono(icono_nombre, 14), False, False, 0)
    etiqueta(contenido, texto)
    boton_menu.add(contenido)
    popover = Gtk.Popover()
    lista = caja(True, 2, "dropdown-list")
    for etiqueta_opcion, valor in opciones:
        item = Gtk.Button()
        item.set_relief(Gtk.ReliefStyle.NONE)
        item.get_style_context().add_class("dropdown-list")
        if activo is not None and valor == activo:
            item.get_style_context().add_class("active")
        texto_item = Gtk.Label(label=str(etiqueta_opcion))
        texto_item.set_xalign(0)
        item.add(texto_item)
        item.connect("clicked", lambda _w, v=valor: (popover.popdown(), on_select(v)))
        lista.pack_start(item, False, False, 0)
    scroll = Gtk.ScrolledWindow()
    scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)
    scroll.set_max_content_height(420)
    scroll.set_propagate_natural_height(True)
    scroll.add(lista)
    popover.add(scroll)
    lista.show_all()
    scroll.show_all()
    popover.hide()
    boton_menu.set_popover(popover)
    if padre is not None:
        meter(padre, boton_menu)
    return boton_menu
