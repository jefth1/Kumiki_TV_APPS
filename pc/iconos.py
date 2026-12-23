"""Íconos de kumikiTV: los mismos trazos de la app del celular, en una cuadrícula de 24."""
import math
import re

import cairo
import gi
gi.require_version("PangoCairo", "1.0")
from gi.repository import Gtk, Pango, PangoCairo  # noqa: E402

import medidas

TRAZOS = {
    "mas": "M5 12h.01M12 12h.01M19 12h.01",
    "estrella": "M12 1.5l3.3 6.7 7.4 1.1-5.4 5.2 1.3 7.4-6.6-3.5-6.6 3.5 1.3-7.4-5.4-5.2 7.4-1.1Z",
    "reiniciar": "M3 4v6h6M3 10a9 9 0 1 1 .6 6",
    "info": "M22 12a10 10 0 1 1-20 0a10 10 0 1 1 20 0M12 11v6M12 7v.2",
    "adelante": "M9 5l7 7-7 7",
    "atras": "M15 5l-7 7 7 7",
    "listo": "M4 12l5 5L20 6",
    "casa": "M3 11.5 12 4l9 7.5M5.5 9.5V19q0 1 1 1h11q1 0 1-1V9.5M10 20v-5.5h4V20",
    "tv": "M3 6h18q1 0 1 1v11q0 1-1 1H3q-1 0-1-1V7q0-1 1-1ZM8 2l4 4 4-4M8 22h8",
    "cine": "M3 9h18v10q0 2-2 2H5q-2 0-2-2ZM3 9l-1-4 18-3 1 4ZM7 4l3 4m4-5 3 4",
    "series": "M4 9H20Q22 9 22 11V19Q22 21 20 21H4Q2 21 2 19V11Q2 9 4 9ZM5 6H19M8 3H16"
              "M10.5 12.5L14.5 15L10.5 17.5Z",
    "filtro": "M3 5h18M6 12h12M9 19h6",
    "desplegar": "M6 9l6 6 6-6",
    "buscar": "M17 10.5a6.5 6.5 0 1 1-13 0a6.5 6.5 0 1 1 13 0M15.5 15.5 21 21",
    "cuenta": "M16 8a4 4 0 1 1-8 0a4 4 0 1 1 8 0M4 21Q4 15 12 15Q20 15 20 21",
    "play": "M6 4Q6 2 8 3l13 8q1.5 1 0 2L8 21q-2 1-2-1Z",
    "cerrar": "M5 5l14 14M5 19 19 5",
    "volver": "M20 12H4M11 5l-7 7 7 7",
    "pausa": "M8 5v14M16 5v14",
    "siguiente": "M6 5.5Q6 4.5 7 5l9 6.2q1 .8 0 1.6L7 19q-1 .5-1-.5ZM19 5v14",
    "enlace": "M10 13a5 5 0 0 0 7.6.5l3-3a5 5 0 0 0-7.1-7l-1.8 1.8M14 11a5 5 0 0 0-7.6-.5l-3 3"
              "a5 5 0 0 0 7.1 7l1.8-1.8",
    "clave": "M5 10H19Q20 10 20 11V20Q20 21 19 21H5Q4 21 4 20V11Q4 10 5 10ZM7 10V8A5 5 0 1 1 17 8"
             "V10M12 14V17",
    # Propios de la PC, con el mismo grueso y las mismas esquinas.
    "atras10": "M3 4v6h6M3 10a9 9 0 1 1 .6 6",
    "adelante10": "M21 4v6h-6M21 10a9 9 0 1 0-.6 6",
    "completa": "M4 9V5Q4 4 5 4H9M15 4H19Q20 4 20 5V9M20 15V19Q20 20 19 20H15M9 20H5Q4 20 4 19V15",
    "reducir": "M9 4V8Q9 9 8 9H4M20 9H16Q15 9 15 8V4M15 20V16Q15 15 16 15H20M4 15H8Q9 15 9 16V20",
    "volumen": "M4 9.5H7L12 5V19L7 14.5H4ZM15.5 9Q18 12 15.5 15M18.5 6Q23 12 18.5 18",
    "volumen_bajo": "M4 9.5H7L12 5V19L7 14.5H4ZM15.5 9Q18 12 15.5 15",
    "mudo": "M4 9.5H7L12 5V19L7 14.5H4ZM16 9.5L21 14.5M21 9.5L16 14.5",
    "audio": "M9 18V6L19 4V16M9 18a2.5 2.5 0 1 1-5 0a2.5 2.5 0 1 1 5 0M19 16a2.5 2.5 0 1 1-5 0"
             "a2.5 2.5 0 1 1 5 0",
    "subtitulos": "M4 5H20Q22 5 22 7V17Q22 19 20 19H4Q2 19 2 17V7Q2 5 4 5ZM6 15H11M14 15H18"
                  "M6 11H9M12 11H18",
    "quitar": "M4 7H20M9 7V5Q9 4 10 4H14Q15 4 15 5V7M6 7L7 19Q7 20 8 20H16Q17 20 17 19L18 7",
    "salir": "M14 4H6Q5 4 5 5V19Q5 20 6 20H14M10 12H21M17 8L21 12L17 16",
    "teclado": "M4 6H20Q22 6 22 8V16Q22 18 20 18H4Q2 18 2 16V8Q2 6 4 6ZM6 10h.01M10 10h.01"
               "M14 10h.01M18 10h.01M8 14H16",
    "agregar": "M12 5V19M5 12H19",
    "aviso": "M12 3.5L22 20H2ZM12 10V14.5M12 17.2v.2",
    "guardado": "M6 4H18V20L12 15.5L6 20Z",
    "medias": "M12 7V12L15.5 14M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0",
}
RELLENOS = {"play", "estrella"}
GRUESOS = {"mas": 3.5}
_FICHAS = re.compile(r"[A-Za-z]|[-+]?(?:\d*\.\d+|\d+)")
_CUANTOS = {"M": 2, "L": 2, "H": 1, "V": 1, "Q": 4, "A": 7, "Z": 0}
_listos = {}


def _ordenes(trazo):
    """Trazo SVG → órdenes absolutas."""
    fichas = _FICHAS.findall(trazo)
    salida, i, letra = [], 0, ""
    x = y = x0 = y0 = 0.0
    while i < len(fichas):
        if fichas[i].isalpha():
            letra = fichas[i]
            i += 1
        orden, relativo = letra.upper(), letra.islower()
        n = _CUANTOS[orden]
        v = [float(f) for f in fichas[i:i + n]]
        i += n
        dx, dy = (x, y) if relativo else (0.0, 0.0)
        if orden == "Z":
            salida.append(("Z",))
            x, y = x0, y0
            continue
        if orden == "H":
            x = v[0] + dx
        elif orden == "V":
            y = v[0] + dy
        elif orden == "Q":
            control = (v[0] + dx, v[1] + dy)
            fin = (v[2] + dx, v[3] + dy)
            salida.append(("Q", x, y, *control, *fin))
            x, y = fin
            continue
        elif orden == "A":
            fin = (v[5] + dx, v[6] + dy)
            salida.append(("A", x, y, v[0], v[3] != 0, v[4] != 0, *fin))
            x, y = fin
            continue
        else:
            x, y = v[0] + dx, v[1] + dy
        salida.append(("M" if orden == "M" else "L", x, y))
        if orden == "M":
            x0, y0 = x, y
            letra = "l" if relativo else "L"
    return salida


def _arco(cr, x1, y1, r, grande, barrido, x2, y2):
    """Arco circular de SVG (todos los íconos usan radios iguales)."""
    d = math.hypot(x2 - x1, y2 - y1)
    if not d:
        return
    r = max(r, d / 2)
    alto = math.sqrt(max(0.0, r * r - d * d / 4))
    lado = 1 if grande != barrido else -1
    cx = (x1 + x2) / 2 + lado * alto * (y1 - y2) / d
    cy = (y1 + y2) / 2 + lado * alto * (x2 - x1) / d
    a, b = math.atan2(y1 - cy, x1 - cx), math.atan2(y2 - cy, x2 - cx)
    (cr.arc if barrido else cr.arc_negative)(cx, cy, r, a, b)


def trazar(cr, nombre, x, y, tam):
    """Dibuja el ícono con la fuente (color) que tenga puesta `cr`."""
    ordenes = _listos.get(nombre)
    if ordenes is None:
        ordenes = _listos[nombre] = _ordenes(TRAZOS[nombre])
    cr.save()
    cr.translate(x, y)
    cr.scale(tam / 24, tam / 24)
    cr.new_path()
    for orden, *v in ordenes:
        if orden == "M":
            cr.move_to(*v)
        elif orden == "L":
            cr.line_to(*v)
        elif orden == "Q":
            ax, ay, cx, cy, bx, by = v
            cr.curve_to(ax + 2 / 3 * (cx - ax), ay + 2 / 3 * (cy - ay),
                        bx + 2 / 3 * (cx - bx), by + 2 / 3 * (cy - by), bx, by)
        elif orden == "A":
            _arco(cr, *v)
        else:
            cr.close_path()
    if nombre in RELLENOS:
        cr.fill()
    else:
        cr.set_line_width(GRUESOS.get(nombre, 1.8))
        cr.set_line_cap(cairo.LINE_CAP_ROUND)
        cr.set_line_join(cairo.LINE_JOIN_ROUND)
        cr.stroke()
    cr.restore()


class Icono(Gtk.DrawingArea):
    """Toma el color del texto de su botón, incluso cuando cambia al pasar el ratón."""

    def __init__(self, nombre, tam=20):
        super().__init__()
        self.set_has_window(False)
        self.nombre = nombre
        self.tam = tam
        self.set_halign(Gtk.Align.CENTER)
        self.set_valign(Gtk.Align.CENTER)
        self.get_style_context().add_class("icono")
        self.connect("draw", self._dibujar)
        self.medir()
        medidas.seguir(self)

    def medir(self):
        lado = medidas.e(self.tam)
        self.set_size_request(lado, lado)

    def poner(self, nombre):
        if nombre != self.nombre:
            self.nombre = nombre
            self.queue_draw()

    def _dibujar(self, _w, cr):
        w, h = self.get_allocated_width(), self.get_allocated_height()
        lado = min(w, h, medidas.e(self.tam))
        color = self.get_style_context().get_color(self.get_state_flags())
        cr.set_source_rgba(color.red, color.green, color.blue, color.alpha)
        x, y = (w - lado) / 2, (h - lado) / 2
        trazar(cr, self.nombre, x, y, lado)
        if self.nombre in ("atras10", "adelante10"):
            letra = self.create_pango_layout("10")
            letra.set_font_description(Pango.FontDescription(f"Geist Bold {lado * 0.36:.0f}px"))
            _, medida = letra.get_pixel_extents()
            cr.move_to(x + lado / 2 - medida.width / 2 - medida.x,
                       y + lado / 2 - medida.height / 2 + lado * 0.03)
            PangoCairo.show_layout(cr, letra)
        return False
