"""La escena nocturna: la bahía y los tres gatos de espaldas, con las colas que se mecen.

Es la misma lámina de la app del celular, en sus coordenadas originales (1672 × 941). Se
guarda ya escalada, así que por cuadro solo se vuelven a pintar las tres colas.
"""
import math
from collections import OrderedDict
from dataclasses import dataclass

import cairo
from gi.repository import Gdk, GdkPixbuf, GLib, Gtk, Pango, PangoCairo

import medidas
import sello
from comun import ROOT
from movimiento import activas

FONDO = (10 / 255, 12 / 255, 32 / 255)      # #0A0C20
ANCHO, ALTO = 1672, 941
OREJAS, MURO = 446, 695                     # alturas de los gatos dentro de la lámina
# Cola: raíz sobre la que gira, esquina donde va, duración del vaivén y ángulos.
COLAS = (
    ("cola_haku", (1178, 703), (1129, 702), 7200, (0, 0, 5, -2, 3, 0, 0)),
    ("cola_kumi", (1325, 693), (1270, 692), 9400, (0, -4, 2, -3, 0, 0, 0)),
    ("cola_suki", (1455, 688), (1397, 687), 11800, (0, 0, 0, 3.5, -2.5, 1.5, 0)),
)
CUADRO_MS = 33


@dataclass(frozen=True)
class Encuadre:
    """Dónde cae la lámina, y cuánto se oscurecen su izquierda (`lado`) y su cielo (`techo`)."""
    escala: float
    x: float
    y: float
    lado: float = 0.0
    techo: float = 0.0

    def hacia(self, otro, t):
        return Encuadre(*(a + (b - a) * t for a, b in (
            (self.escala, otro.escala), (self.x, otro.x), (self.y, otro.y),
            (self.lado, otro.lado), (self.techo, otro.techo))))


def completa(w, h, acerca=1.0, techo=1.0):
    """La lámina cubre toda la ventana (bienvenida y acceso)."""
    escala = max(w / ANCHO, h / ALTO) * acerca
    return Encuadre(escala, (w - ANCHO * escala) * 0.96, (h - ALTO * escala) * 0.66, 0.0, techo)


def banda(w, h, barra):
    """La lámina a la derecha de la cabecera, con los gatos enteros debajo de la barra."""
    muro = h - medidas.e(46)
    escala = max(0.2, (muro - barra - medidas.e(10)) / (MURO - OREJAS))
    escala = min(escala, w * 0.72 / ANCHO)
    return Encuadre(escala, w - ANCHO * escala, muro - MURO * escala, 1.0, 0.0)


def _curva(t):
    """FastOutSlowIn, la curva con la que se mecen en el celular."""
    a = b = t
    for _ in range(5):
        x = 3 * (1 - a) ** 2 * a * 0.4 + 3 * (1 - a) * a * a * 0.2 + a ** 3
        d = 3 * (1 - a) ** 2 * 0.4 + 6 * (1 - a) * a * (0.2 - 0.4) + 3 * a * a * (1 - 0.2)
        a -= (x - b) / d if d else 0
    return 3 * (1 - a) * a * a + a ** 3


def _angulo(ms, duracion, angulos):
    pos = (ms % duracion) / duracion * (len(angulos) - 1)
    i = min(int(pos), len(angulos) - 2)
    return angulos[i] + (angulos[i + 1] - angulos[i]) * _curva(pos - i)


def _imagen(nombre):
    pix = GdkPixbuf.Pixbuf.new_from_file(str(ROOT / "arte" / nombre))
    return Gdk.cairo_surface_create_from_pixbuf(pix, 1, None)


class Noche:
    def __init__(self):
        self.ms = 0
        self.lamina = _imagen("noche.jpg")
        # A la mitad: al reducir mucho la lámina original salen dientes en los tejados.
        self.media = cairo.ImageSurface(cairo.FORMAT_RGB24, ANCHO // 2, ALTO // 2)
        cr = cairo.Context(self.media)
        cr.scale(0.5, 0.5)
        cr.set_source_surface(self.lamina)
        cr.get_source().set_filter(cairo.FILTER_GOOD)
        cr.paint()
        self.colas = [(_imagen(nombre + ".png"), *resto) for nombre, *resto in COLAS]
        self._bases = OrderedDict()

    def _lamina(self, cr, enc):
        media = enc.escala < 0.56
        cr.save()
        cr.translate(enc.x, enc.y)
        factor = enc.escala * (2 if media else 1)
        cr.scale(factor, factor)
        cr.set_source_surface(self.media if media else self.lamina)
        cr.get_source().set_filter(cairo.FILTER_BILINEAR)
        cr.get_source().set_extend(cairo.EXTEND_PAD)
        # Con EXTEND_PAD la orilla no se transparenta; el rectángulo evita que se alargue.
        cr.rectangle(0, 0, ANCHO / (2 if media else 1), ALTO / (2 if media else 1))
        cr.fill()
        cr.restore()

    @staticmethod
    def _sombras(cr, w, h, enc):
        """Oscurece arriba y abajo (y la izquierda) para que se lea lo que va encima."""
        vertical = cairo.LinearGradient(0, 0, 0, h)
        for punto, alfa in ((0, 0.72), (0.36, 0), (0.62, 0), (1, 1)):
            vertical.add_color_stop_rgba(punto, *FONDO, alfa)
        cr.set_source(vertical)
        cr.paint()
        if enc.techo > 0:
            techo = cairo.LinearGradient(0, 0, 0, h * 0.55)
            techo.add_color_stop_rgba(0, *FONDO, enc.techo)
            techo.add_color_stop_rgba(1, *FONDO, 0)
            cr.set_source(techo)
            cr.paint()
        # Donde la lámina no llega a la izquierda, su orilla siempre se funde con la noche.
        fuerza = max(enc.lado, min(1.0, enc.x / (w * 0.05)))
        if fuerza > 0:
            lado = cairo.LinearGradient(max(0, enc.x), 0, w, 0)
            for punto, alfa in ((0, 1), (0.16, 0.86), (0.4, 0.4), (0.62, 0)):
                lado.add_color_stop_rgba(punto, *FONDO, alfa * fuerza)
            cr.set_source(lado)
            cr.paint()

    def _colas(self, cr, enc):
        for imagen, raiz, lugar, duracion, angulos in self.colas:
            cr.save()
            cr.translate(enc.x, enc.y)
            cr.scale(enc.escala, enc.escala)
            cr.translate(*raiz)
            cr.rotate(math.radians(_angulo(self.ms, duracion, angulos)))
            cr.translate(-raiz[0], -raiz[1])
            cr.set_source_surface(imagen, *lugar)
            cr.paint()
            cr.restore()

    def zonas(self, enc):
        """Rectángulos donde se mueven las colas: lo único que cambia en cada cuadro."""
        for imagen, _raiz, (x, y), *_ in self.colas:
            yield (int(enc.x + (x - 16) * enc.escala), int(enc.y + (y - 6) * enc.escala),
                   int((imagen.get_width() + 32) * enc.escala) + 2,
                   int((imagen.get_height() + 14) * enc.escala) + 2)

    def pintar(self, cr, w, h, enc):
        """Pinta la escena de w × h guardando la lámina ya escalada."""
        escala = max(1, int(round(cr.user_to_device_distance(1, 0)[0])))
        llave = (int(w), int(h), enc, escala)
        base = self._bases.get(llave)
        if base is None:
            base = cr.get_target().create_similar(cairo.Content.COLOR, int(w), int(h))
            c = cairo.Context(base)
            c.set_source_rgb(*FONDO)
            c.paint()
            self._lamina(c, enc)
            self._sombras(c, w, h, enc)
            self._bases[llave] = base
            while len(self._bases) > 3:
                self._bases.popitem(last=False)
        cr.set_source_surface(base)
        cr.rectangle(0, 0, w, h)
        cr.fill()
        # Las colas llevan encima la misma sombra que el resto de la escena.
        for x, y, ancho, alto in self.zonas(enc):
            if y >= h or x >= w or x + ancho <= 0:
                continue
            cr.save()
            cr.rectangle(x, y, ancho, min(alto, h - y))
            cr.clip()
            recorte = cr.clip_extents()
            if recorte[2] > recorte[0] and recorte[3] > recorte[1]:
                cr.push_group()
                self._colas(cr, enc)
                cr.set_operator(cairo.OPERATOR_ATOP)
                self._sombras(cr, w, h, enc)
                cr.pop_group_to_source()
                cr.paint()
            cr.restore()

    def pintar_libre(self, cr, w, h, enc, alfa=1.0):
        """Lo mismo sin guardar nada, para cuando el encuadre cambia en cada cuadro."""
        cr.save()
        cr.rectangle(0, 0, w, h)
        cr.clip()
        cr.set_source_rgb(*FONDO)
        cr.paint()
        self._lamina(cr, enc)
        self._colas(cr, enc)
        self._sombras(cr, w, h, enc)
        if alfa < 1:
            cr.set_source_rgba(*FONDO, 1 - alfa)
            cr.paint()
        cr.restore()


class Reloj:
    """Mece las colas a 30 cuadros por segundo, solo mientras `puede()` diga que sí."""

    def __init__(self, noche, puede, repintar):
        self.noche, self.puede, self.repintar = noche, puede, repintar
        self._id = GLib.timeout_add(CUADRO_MS, self._cuadro)

    def _cuadro(self):
        if activas() and self.puede():
            self.noche.ms += CUADRO_MS
            self.repintar()
        return True

    def parar(self):
        if self._id:
            GLib.source_remove(self._id)
            self._id = None


# ------------------------------------------------------------------ marca
SELLO, LETRA, HUECO = 34, 23, 11


def medir_marca(widget):
    letra = widget.create_pango_layout("")
    letra.set_font_description(Pango.FontDescription(f"Geist, Noto Sans Bold {LETRA}px"))
    letra.set_markup('<span letter_spacing="-1000">kumikiTV</span>')
    ancho, alto = letra.get_pixel_size()
    return letra, SELLO + HUECO + ancho, max(SELLO, alto)


def pintar_marca(cr, widget, x, y, k=1.0, alfa=1.0):
    """El sello y el nombre, con la esquina en (x, y); `k` los agranda parejos."""
    letra, _ancho, alto = medir_marca(widget)
    cr.save()
    cr.translate(x, y)
    cr.scale(k, k)
    if alfa < 1:
        cr.push_group()
    sello.dibujar(cr, SELLO / 2, alto / 2, SELLO / 2, sello.PAPEL, lleno=True)
    cr.set_source_rgb(*sello.PAPEL)
    cr.move_to(SELLO + HUECO, (alto - letra.get_pixel_size()[1]) / 2)
    PangoCairo.show_layout(cr, letra)
    if alfa < 1:
        cr.pop_group_to_source()
        cr.paint_with_alpha(alfa)
    cr.restore()


class Marca(Gtk.DrawingArea):
    def __init__(self):
        super().__init__()
        self.set_has_window(False)
        self.set_valign(Gtk.Align.CENTER)
        self.visible = True
        self.connect("draw", self._dibujar)
        self.connect("style-updated", lambda *_: self.medir())
        self.medir()
        medidas.seguir(self)

    def medir(self):
        _, ancho, alto = medir_marca(self)
        self.set_size_request(int(ancho * medidas.factor) + 2, int(alto * medidas.factor) + 1)

    def _dibujar(self, _w, cr):
        if self.visible:
            pintar_marca(cr, self, 0, 0, medidas.factor)
        return False
