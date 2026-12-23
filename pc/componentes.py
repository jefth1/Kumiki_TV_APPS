"""Piezas GTK de kumikiTV: botones, tarjetas, tiras, menús y estados."""
import math

import cairo
from gi.repository import GLib, Gtk, Pango

from carteles import REALCE, SUPERFICIE, LILA, Cartel, redondo
from iconos import Icono
from medidas import e
from movimiento import Desplazamiento, activas, animar, salida
from util import (clave, duracion_desde_texto, duracion_legible, limpiar_titulo_episodio, anio_de,
                  rating, titulo_visible)

FILETE = (52 / 255, 57 / 255, 96 / 255)     # #343960


# ------------------------------------------------------------------ básicos
def clases(widget, nombres):
    for nombre in (nombres or "").split():
        widget.get_style_context().add_class(nombre)
    return widget


def poner_clase(widget, nombre, si):
    contexto = widget.get_style_context()
    (contexto.add_class if si else contexto.remove_class)(nombre)


def caja(vertical=False, gap=0, clase=None, margen=0):
    widget = Gtk.Box(orientation=Gtk.Orientation.VERTICAL if vertical
                     else Gtk.Orientation.HORIZONTAL, spacing=e(gap))
    if margen:
        for poner in (widget.set_margin_start, widget.set_margin_end,
                      widget.set_margin_top, widget.set_margin_bottom):
            poner(e(margen))
    return clases(widget, clase)


def meter(padre, hijo, expandir=False, relleno=True):
    padre.pack_start(hijo, expandir, relleno, 0)
    return hijo


def etiqueta(padre, texto="", clase=None, wrap=False, lineas=None, xalign=0,
             tooltip=None, max_chars=None):
    widget = Gtk.Label(label=str(texto if texto is not None else ""))
    widget.set_xalign(xalign)
    widget.set_yalign(0.5)
    clases(widget, clase)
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


def angosta(etq):
    """Etiqueta que acepta el ancho que le den y recorta con «…»."""
    etq.set_max_width_chars(1)
    return etq


def entera(etq):
    """Etiqueta que nunca se recorta."""
    etq.set_ellipsize(Pango.EllipsizeMode.NONE)
    return etq


def icono(nombre, tam=20):
    return Icono(nombre, tam)


def boton(padre, texto="", fn=None, clase="", icono_nombre=None, tooltip=None, ancho=None,
          recortar=True):
    widget = clases(Gtk.Button(), clase)
    contenido = caja(False, 9)
    contenido.set_halign(Gtk.Align.CENTER)
    if icono_nombre:
        meter(contenido, icono(icono_nombre, 18))
    if texto:
        letra = etiqueta(contenido, texto, None, xalign=0.5)
        if not recortar:
            entera(letra)
    widget.add(contenido)
    if fn:
        widget.connect("clicked", lambda _: fn())
    if tooltip:
        widget.set_tooltip_text(tooltip)
    if ancho:
        widget.set_size_request(e(ancho), -1)
    if padre is not None:
        meter(padre, widget)
    return widget


def actualizar_boton(widget, texto=None, icono_nombre=None):
    """Cambia el texto o el ícono de un botón hecho con boton()."""
    contenido = widget.get_child()
    for hijo in contenido.get_children() if contenido else []:
        if texto is not None and isinstance(hijo, Gtk.Label):
            hijo.set_text(texto)
        elif icono_nombre and isinstance(hijo, Icono):
            hijo.poner(icono_nombre)


def boton_icono(padre, nombre, fn=None, tooltip=None, clase="icon", tam=20):
    widget = clases(Gtk.Button(), clase)
    widget.add(icono(nombre, tam))
    widget.set_valign(Gtk.Align.CENTER)
    if fn:
        widget.connect("clicked", lambda _: fn())
    if tooltip:
        widget.set_tooltip_text(tooltip)
        widget.get_accessible().set_name(tooltip)
    if padre is not None:
        meter(padre, widget)
    return widget


def separador(padre, margen=0):
    widget = clases(Gtk.Box(), "divider")
    widget.set_size_request(-1, 1)
    widget.set_margin_top(e(margen))
    widget.set_margin_bottom(e(margen))
    if padre is not None:
        meter(padre, widget)
    return widget


def campo(padre, nombre, pista="", password=False, proposito=None):
    etiqueta(padre, nombre, "campo-nombre")
    widget = clases(Gtk.Entry(), "field")
    widget.set_placeholder_text(pista)
    widget.set_visibility(not password)
    widget.set_input_purpose(proposito or Gtk.InputPurpose.FREE_FORM)
    widget.get_accessible().set_name(nombre)
    return meter(padre, widget)


def check(padre, texto, activo=True):
    widget = Gtk.CheckButton.new_with_label(texto)
    widget.set_active(activo)
    return meter(padre, widget)


def progreso(padre, fraccion=0.0):
    widget = Gtk.ProgressBar()
    widget.set_fraction(max(0.0, min(1.0, float(fraccion or 0))))
    widget.set_valign(Gtk.Align.CENTER)
    if padre is not None:
        meter(padre, widget)
    return widget


def play_redondo():
    marca = clases(caja(), "play-redondo")
    marca.set_valign(Gtk.Align.CENTER)
    marca.pack_start(icono("play", 15), True, True, 0)
    return marca


def menu_opciones(padre, texto, opciones, on_select, clase="", icono_nombre=None, activo=None,
                  tooltip=None):
    """Botón que abre una lista corta. opciones: (texto, valor[, ícono])."""
    widget = clases(Gtk.MenuButton(), clase)
    contenido = caja(False, 9)
    if icono_nombre:
        meter(contenido, icono(icono_nombre, 20))
    if texto:
        entera(etiqueta(contenido, texto))
        meter(contenido, icono("desplegar", 16))
    widget.add(contenido)
    if tooltip:
        widget.set_tooltip_text(tooltip)
        widget.get_accessible().set_name(tooltip)
    popover = Gtk.Popover()
    popover.set_position(Gtk.PositionType.BOTTOM)
    lista = caja(True, 2)
    for nombre, valor, *resto in opciones:
        item = boton(lista, nombre, None, "active" if activo is not None and valor == activo else "",
                     icono_nombre=resto[0] if resto else
                     "listo" if activo is not None and valor == activo else None, recortar=False)
        item.get_child().set_halign(Gtk.Align.START)
        item.connect("clicked", lambda _w, v=valor: (popover.popdown(), on_select(v)))
    popover.add(lista)
    lista.show_all()
    widget.set_popover(popover)
    if padre is not None:
        meter(padre, widget)
    return widget


# ------------------------------------------------------------------ elegir entre pocas cosas
class Deslizante(Gtk.Box):
    """Fila de botones con una marca que se desliza hasta el elegido."""

    def __init__(self, gap=0):
        super().__init__(orientation=Gtk.Orientation.HORIZONTAL, spacing=e(gap))
        self.botones = {}
        self.activo = None
        self._desde = None
        self._t = 1.0
        self._detener = lambda: None
        self.connect("draw", self._pintar)

    def agregar(self, valor, widget):
        self.botones[valor] = widget
        self.pack_start(widget, False, False, 0)

    def elegir(self, valor, suave=True):
        if valor == self.activo:
            return
        self._detener()
        self._desde = self._lugar() if suave else None
        self.activo = valor
        for v, widget in self.botones.items():
            poner_clase(widget, "active", v == valor)

        def paso(t):
            self._t = t
            self.queue_draw()

        self._t = 0.0
        self._detener = animar(self, 260 if self._desde else 0, paso)

    def _zona(self, widget):
        punto = widget.translate_coordinates(self, 0, 0)
        if not punto or widget.get_allocated_width() <= 1:
            return None
        return (punto[0], punto[1], widget.get_allocated_width(), widget.get_allocated_height())

    def _lugar(self):
        widget = self.botones.get(self.activo)
        hacia = self._zona(widget) if widget is not None else None
        if hacia and self._desde and self._t < 1:
            t = salida(self._t)
            return tuple(a + (b - a) * t for a, b in zip(self._desde, hacia))
        return hacia

    def _pintar(self, _w, cr):
        lugar = self._lugar()
        if lugar:
            self.marca(cr, *lugar)
        return False

    def marca(self, cr, x, y, w, h):
        raise NotImplementedError


class Segmentos(Deslizante):
    """El control «Películas | Series | A medias» del celular."""

    def __init__(self, opciones, elegido, al_elegir):
        super().__init__()
        self.set_halign(Gtk.Align.START)
        self.set_valign(Gtk.Align.CENTER)
        for valor, texto in opciones:
            widget = boton(None, texto, lambda v=valor: al_elegir(v), "segmento", recortar=False)
            widget.set_margin_top(e(5))
            widget.set_margin_bottom(e(5))
            self.agregar(valor, widget)
        self.get_children()[0].set_margin_start(e(5))
        self.get_children()[-1].set_margin_end(e(5))
        self.elegir(elegido, suave=False)

    def _pintar(self, w, cr):
        ancho, alto = self.get_allocated_width(), self.get_allocated_height()
        redondo(cr, 0.5, 0.5, ancho - 1, alto - 1, e(15))
        cr.set_source_rgba(*SUPERFICIE, 0.94)
        cr.fill_preserve()
        cr.set_source_rgba(*FILETE, 0.8)
        cr.set_line_width(1)
        cr.stroke()
        return super()._pintar(w, cr)

    def marca(self, cr, x, y, w, h):
        redondo(cr, x, y, w, h, e(11))
        cr.set_source_rgb(*LILA)
        cr.fill()


class Pestanas(Deslizante):
    """Las secciones de la barra: la pastilla va detrás del ícono, como en el celular."""

    def _zona(self, widget):
        dibujo = widget.get_child().get_children()[0]
        punto = dibujo.translate_coordinates(self, 0, 0)
        if not punto or dibujo.get_allocated_width() <= 1:
            return None
        w, h = e(48), e(30)
        return (punto[0] + dibujo.get_allocated_width() / 2 - w / 2,
                punto[1] + dibujo.get_allocated_height() / 2 - h / 2, w, h)

    def marca(self, cr, x, y, w, h):
        redondo(cr, x, y, w, h, h / 2)
        cr.set_source_rgba(*LILA, 0.2)
        cr.fill()


# ------------------------------------------------------------------ tarjetas
def portada(row):
    return row.get("cover") or row.get("stream_icon") or row.get("movie_image")


def calidad(nombre):
    texto = f" {str(nombre or '').lower()} "
    return "4K" if "4k" in texto or "uhd" in texto else ""


def _con_raton(widget, cartel):
    widget.connect("enter-notify-event", lambda *_: cartel.realzar(True) and None)
    widget.connect("leave-notify-event", lambda *_: cartel.realzar(False) and None)


class TarjetaPoster(Gtk.Button):
    """Cartel con su calificación, el título y el año. Se reutiliza con poner()."""

    ANCHO = 158

    def __init__(self, on_open, ancho=None):
        super().__init__()
        clases(self, "poster")
        columna = caja(True, 0)
        self.cartel = Cartel(None, width=ancho or 60, height=int((ancho or 60) * 1.5), radius=12,
                             max_px=440, proporcion=None if ancho else 1.5)
        meter(columna, self.cartel)
        self.titulo = angosta(etiqueta(columna, "", "poster-titulo", wrap=True, lineas=2))
        self.titulo.set_margin_top(e(8))
        self.titulo.set_yalign(0)
        self.anio = angosta(etiqueta(columna, "", "poster-anio"))
        self.add(columna)
        self.connect("clicked", lambda _w: on_open(self.kind, self.row, self.cartel))
        _con_raton(self, self.cartel)

    @staticmethod
    def alto(ancho):
        """Lo que mide una tarjeta de ese ancho con dos renglones de título."""
        return int((ancho - e(12)) * 1.5) + e(12 + 8 + 42 + 20)

    def poner(self, kind, row):
        self.kind, self.row, self.llave = kind, row, clave(kind, row)
        titulo = titulo_visible(row, "Sin título")
        self.titulo.set_text(titulo)
        self.anio.set_text(anio_de(row))
        self.cartel.simbolo = "series" if kind == "series" else "cine"
        self.cartel.cambiar(portada(row), titulo, rating(row), calidad(row.get("name")))
        self.set_tooltip_text(str(row.get("name") or ""))
        return self


class Pendiente(Gtk.Overlay):
    """Algo a medias: cartel, cuánto falta, su barra y «Continuar»."""

    ANCHO = 396

    def __init__(self, item, al_seguir, al_ver, al_quitar):
        super().__init__()
        self.foco = tarjeta = clases(Gtk.Button(), "tarjeta")
        tarjeta.llave = item["llave"]
        fila = caja(False, 16, margen=11)
        self.cartel = Cartel(item.get("cartel"), width=96, height=144, radius=10)
        meter(fila, self.cartel)
        textos = caja(True, 6)
        textos.set_valign(Gtk.Align.CENTER)
        angosta(etiqueta(textos, item["titulo"], "nombre", wrap=True, lineas=2))
        angosta(etiqueta(textos, item["meta"], "muted"))
        if item.get("fraccion"):
            barra = progreso(textos, item["fraccion"])
            barra.set_margin_top(e(3))
        accion = clases(caja(False, 8), "pastilla")
        accion.set_halign(Gtk.Align.START)
        accion.set_margin_top(e(7))
        meter(accion, icono("play", 15))
        entera(etiqueta(accion, "Continuar"))
        meter(textos, accion)
        meter(fila, textos, True)
        tarjeta.add(fila)
        tarjeta.connect("clicked", lambda _w: al_seguir(item))
        tarjeta.set_tooltip_text(item["titulo"])
        self.add(tarjeta)
        mas = menu_opciones(None, "", [("Ver ficha", "ver", "info"),
                                       ("Quitar de Seguir viendo", "quitar", "cerrar")],
                            lambda v: (al_ver if v == "ver" else al_quitar)(item),
                            clase="icon", icono_nombre="mas",
                            tooltip=f"Opciones de {item['titulo']}")
        # Con flechas se va de tarjeta en tarjeta; la tecla Menú abre estas opciones.
        mas.set_can_focus(False)
        tarjeta.connect("popup-menu", lambda _w: mas.clicked() or True)
        mas.set_halign(Gtk.Align.END)
        mas.set_valign(Gtk.Align.END)
        mas.set_margin_end(e(13))
        mas.set_margin_bottom(e(13))
        self.add_overlay(mas)
        self.set_size_request(e(self.ANCHO), -1)


class FilaEpisodio(Gtk.Button):
    def __init__(self, episodio, serie, on_play, progreso_item=None, con_imagen=False, toca=False):
        super().__init__()
        clases(self, "fila-capitulo toca" if toca else "fila-capitulo")
        self.connect("clicked", lambda _w: on_play(episodio))
        info = episodio.get("info")
        info = info if isinstance(info, dict) else {}
        fila = caja(False, 16)
        fila.set_margin_top(e(12))
        fila.set_margin_bottom(e(12))
        numero = etiqueta(fila, f"E{episodio.get('episode_num') or '?'}",
                          "numero lila" if toca else "numero muted")
        numero.set_size_request(e(44), -1)
        if con_imagen:
            meter(fila, Cartel(info.get("movie_image"), width=132, height=74, radius=8,
                               max_px=300, simbolo="series"))
        texto = caja(True, 4)
        texto.set_valign(Gtk.Align.CENTER)
        nombre = limpiar_titulo_episodio(episodio.get("title"), serie.get("name") or "")
        angosta(etiqueta(texto, nombre or f"Capítulo {episodio.get('episode_num') or ''}", "nombre"))
        visto = progreso_item or {}
        segundos, total = visto.get("seconds", 0), visto.get("duration") or 0
        try:
            dura = int(float(info.get("duration_secs") or 0))
        except (TypeError, ValueError):
            dura = 0
        dura = duracion_legible(dura or duracion_desde_texto(info.get("duration")))
        a_medias = segundos > 20 and total
        partes = [f"Quedan {duracion_legible(total - segundos)}" if a_medias else "", dura]
        datos = "  ·  ".join(p for p in partes if p)
        if datos:
            angosta(etiqueta(texto, datos, "dim"))
        sinopsis = " ".join(str(info.get("plot") or "").split())
        if a_medias:
            progreso(texto, segundos / total)
        elif sinopsis:
            angosta(etiqueta(texto, sinopsis, "dim"))
        meter(fila, texto, True)
        meter(fila, play_redondo())
        self.add(fila)


# ------------------------------------------------------------------ tiras horizontales
class Tira(Gtk.Box):
    """Título y una fila que se desliza hacia los lados, con flechas para el ratón."""

    def __init__(self, titulo, margen=40, abrir=None, gap=12):
        super().__init__(orientation=Gtk.Orientation.VERTICAL, spacing=e(8))
        cabecera = caja(False, 6)
        cabecera.set_margin_start(e(margen))
        cabecera.set_margin_end(e(margen))
        if abrir:
            b = clases(Gtk.Button(), "titulo-tira")
            dentro = caja(False, 8)
            entera(etiqueta(dentro, titulo, "seccion"))
            meter(dentro, icono("adelante", 20))
            b.add(dentro)
            b.connect("clicked", lambda _w: abrir())
            b.set_can_focus(False)      # con flechas se va de tarjeta en tarjeta; a la sección, por la barra
            meter(cabecera, b)
        else:
            etiqueta(cabecera, titulo, "seccion")
        meter(cabecera, caja(), True)
        self._flechas = [boton_icono(cabecera, nombre, lambda s=sentido: self._pagina(s), pista)
                         for nombre, sentido, pista in (("atras", -1, "Ver los anteriores"),
                                                        ("adelante", 1, "Ver más"))]
        for flecha in self._flechas:
            flecha.set_can_focus(False)
            flecha.set_no_show_all(True)
            flecha.get_child().show()
        meter(self, cabecera)
        scroll = Gtk.ScrolledWindow()
        scroll.set_policy(Gtk.PolicyType.EXTERNAL, Gtk.PolicyType.NEVER)
        scroll.set_can_focus(False)
        self.fila = caja(False, gap)
        self.fila.set_margin_start(e(margen))
        self.fila.set_margin_end(e(margen))
        scroll.add(self.fila)
        sin_autodesplazar(scroll)
        meter(self, scroll)
        self.desplazar = scroll.suave = Desplazamiento(scroll, horizontal=True)
        adj = scroll.get_hadjustment()
        adj.connect("value-changed", self._revisar)
        adj.connect("changed", self._revisar)

    def agregar(self, widget):
        return meter(self.fila, widget)

    def llenar(self, filas, crear, primeras=9):
        """Las que se alcanzan a ver, ya; las demás, en los ratos libres."""
        faltan = iter(filas)

        def tanda(cuantas):
            for _, fila in zip(range(cuantas), faltan):
                self.agregar(crear(fila)).show_all()
                cuantas -= 1
            return cuantas == 0

        if tanda(primeras):
            seguir = GLib.idle_add(lambda: tanda(2), priority=GLib.PRIORITY_LOW)
            self.connect("destroy", lambda _w: GLib.MainContext.default().find_source_by_id(seguir)
                         and GLib.source_remove(seguir))
        return self

    def _pagina(self, sentido):
        adj = self.desplazar.adj
        base = self.desplazar.destino if self.desplazar.destino is not None else adj.get_value()
        self.desplazar.ir(base + sentido * adj.get_page_size() * 0.8)

    def _revisar(self, adj):
        tope = adj.get_upper() - adj.get_page_size()
        hay = tope > 2
        for flecha, puede in zip(self._flechas, (adj.get_value() > 1, adj.get_value() < tope - 1)):
            flecha.set_visible(hay)
            flecha.set_sensitive(puede)


def sin_autodesplazar(scroll):
    """GTK brinca hasta lo que recibe el foco; aquí se desliza (ver armazon._foco_nuevo)."""
    vista = scroll.get_child()
    vista.set_focus_vadjustment(Gtk.Adjustment())
    vista.set_focus_hadjustment(Gtk.Adjustment())


def rejilla(minimo, maximo, fila=14, columna=8):
    flow = Gtk.FlowBox()
    flow.set_homogeneous(True)
    flow.set_selection_mode(Gtk.SelectionMode.NONE)
    flow.set_min_children_per_line(minimo)
    flow.set_max_children_per_line(maximo)
    flow.set_row_spacing(e(fila))
    flow.set_column_spacing(e(columna))
    flow.set_valign(Gtk.Align.START)
    return flow


def en_rejilla(flow, widget):
    """El foco va directo a la tarjeta, no a la celda que la envuelve."""
    celda = Gtk.FlowBoxChild()
    celda.set_can_focus(False)
    celda.add(widget)
    flow.add(celda)
    return widget


# ------------------------------------------------------------------ estados
def _estado(padre, dibujo, clase_icono, titulo, texto):
    contenedor = caja(True, 10)
    contenedor.set_halign(Gtk.Align.CENTER)
    contenedor.set_valign(Gtk.Align.CENTER)
    contenedor.set_margin_top(e(48))
    contenedor.set_margin_bottom(e(48))
    meter(contenedor, clases(icono(dibujo, 44), clase_icono))
    etiqueta(contenedor, titulo, "seccion", xalign=0.5).set_margin_top(e(6))
    detalle = etiqueta(contenedor, texto, "muted", wrap=True, xalign=0.5, max_chars=56)
    detalle.set_justify(Gtk.Justification.CENTER)
    acciones = caja(False, 10)
    acciones.set_halign(Gtk.Align.CENTER)
    acciones.set_margin_top(e(10))
    meter(contenedor, acciones)
    if padre is not None:
        meter(padre, contenedor, True)
    return contenedor, acciones


def estado_vacio(padre, dibujo, titulo, texto, accion_texto=None, accion=None):
    contenedor, acciones = _estado(padre, dibujo, "vacio-icono", titulo, texto)
    if accion_texto and accion:
        boton(acciones, accion_texto, accion, "tonal")
    return contenedor


def estado_error(padre, titulo, texto, reintentar=None, secundario=None, secundario_texto=None):
    contenedor, acciones = _estado(padre, "aviso", "error-icono", titulo, texto)
    if reintentar:
        boton(acciones, "Reintentar", reintentar, "primary", icono_nombre="reiniciar")
    if secundario and secundario_texto:
        boton(acciones, secundario_texto, secundario, "ghost")
    return contenedor


class Esqueleto(Gtk.DrawingArea):
    """La forma de lo que viene, con un brillo que la recorre mientras carga.

    formas(w, h) devuelve los rectángulos (x, y, ancho, alto, radio).
    """

    VUELTA_MS = 1500

    def __init__(self, formas, alto=-1):
        super().__init__()
        self.set_has_window(False)
        self.formas = formas
        self.set_size_request(-1, alto)
        self._inicio = None
        self._t = 0.0
        self.connect("draw", self._dibujar)
        self.connect("map", self._empezar)
        self.connect("unmap", self._parar)
        self._tick = None

    def _empezar(self, *_):
        if self._tick is None and activas():
            self._tick = self.add_tick_callback(self._cuadro)

    def _parar(self, *_):
        if self._tick is not None:
            self.remove_tick_callback(self._tick)
            self._tick = None

    def _cuadro(self, _w, reloj):
        ahora = reloj.get_frame_time() / 1000
        self._inicio = self._inicio if self._inicio is not None else ahora
        t = (ahora - self._inicio) % self.VUELTA_MS / self.VUELTA_MS
        if abs(t - self._t) > 0.018:     # unos 30 cuadros por segundo bastan
            self._t = t
            self.queue_draw()
        return True

    def _dibujar(self, _w, cr):
        w, h = self.get_allocated_width(), self.get_allocated_height()
        centro = -0.3 + 1.6 * self._t
        brillo = cairo.LinearGradient(0, 0, w, h * 0.35)
        for punto, luz in ((0, 0), (centro - 0.22, 0), (centro, 1), (centro + 0.22, 0), (1, 0)):
            tono = tuple(a + (b - a) * luz for a, b in zip(REALCE, (0.19, 0.21, 0.39)))
            brillo.add_color_stop_rgb(max(0, min(1, punto)), *tono)
        cr.set_source(brillo)
        for x, y, ancho, alto, radio in self.formas(w, h):
            redondo(cr, x, y, ancho, alto, radio)
            cr.fill()
        return False


def formas_carteles(columnas):
    def formas(w, h):
        hueco = e(20)
        n = columnas(w) if callable(columnas) else columnas
        ancho = (w - hueco * (n - 1)) / n
        paso = ancho * 1.5 + e(74)
        for fila in range(max(1, math.ceil(h / paso))):
            for i in range(n):
                x, y = i * (ancho + hueco), fila * paso
                yield x, y, ancho, ancho * 1.5, e(12)
                yield x, y + ancho * 1.5 + e(12), ancho * 0.7, e(13), e(7)
    return formas


def formas_canales(w, h):
    paso = e(84)
    for fila in range(max(1, math.ceil(h / paso))):
        y = fila * paso + e(15)
        yield e(66), y, e(76), e(54), e(10)
        yield e(166), y + e(10), w * 0.2, e(14), e(7)
        yield e(166), y + e(34), w * 0.12, e(11), e(6)
        yield w * 0.44, y + e(20), w * 0.4, e(13), e(7)
