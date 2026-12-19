"""El sello KU·MI·KI: marca de kumikiTV y sello de favorito.

Un círculo de filete con tres huellas, una por gato: Haku (pelirrojo), Kumi
(gris con blanco) y Suki (pelirroja con blanco, crema). Se dibuja con Cairo
para que sirva igual a 20 px en una fila que a 96 px en un estado vacío; la
misma geometría está en la lámina de PhotoCraft (kumikitv-logo-huellas).
"""
import math
import time

from gi.repository import Gtk, GLib

# Los tres gatos, en el orden del nombre: KU (Haku), MI (Kumi), KI (Suki).
HAKU = (0.851, 0.478, 0.227)     # #D97A3A pelirrojo
KUMI = (0.663, 0.675, 0.690)     # #A9ACB0 gris
KUMI_BLANCO = (0.937, 0.933, 0.918)
SUKI = (0.941, 0.851, 0.710)     # #F0D9B5 crema
PAPEL = (0.937, 0.933, 0.918)    # #EFEEEA
TINTA = (0.078, 0.082, 0.090)    # #141517
LILA = (0.863, 0.867, 0.953)     # #DCDDF3

GIRO_MS = 520


def _ease(t):
    return 1 - pow(2, -10 * t) if t < 1 else 1.0


def dibujar(cr, cx, cy, radio, tinta=PAPEL, texto=False, giro=0.0, lleno=False):
    """Dibuja el sello centrado en (cx, cy).

    tinta: color del filete y del texto. lleno: fondo de tinta dentro del aro
    (para cuando el sello cae sobre papel, p. ej. en la fila con foco)."""
    cr.save()
    cr.translate(cx, cy)
    cr.rotate(giro)
    grosor = max(1.0, radio * 0.07)
    if lleno:
        cr.set_source_rgb(*TINTA)
        cr.arc(0, 0, radio, 0, 2 * math.pi)
        cr.fill()
    cr.set_source_rgb(*tinta)
    cr.set_line_width(grosor)
    cr.arc(0, 0, radio - grosor / 2, 0, 2 * math.pi)
    cr.stroke()
    if texto and radio >= 22:
        _texto_en_aro(cr, radio * 0.74, radio * 0.22, tinta)
        cr.new_path()  # show_text deja un punto actual: sin esto sale una raya
        cr.set_line_width(max(1.0, grosor * 0.6))
        cr.arc(0, 0, radio * 0.52, 0, 2 * math.pi)
        cr.stroke()
        separacion = radio * 0.27
        for i, color in enumerate((HAKU, KUMI, SUKI)):
            huella(cr, (i - 1) * separacion, 0, separacion * 0.98, color,
                   blanco=color is KUMI)
    else:
        # Sin aro de texto (iconos, favorito, cabecera) las huellas van en
        # triángulo para salir el doble de grandes: Haku y Suki arriba, Kumi abajo.
        u = radio * 0.5
        huella(cr, -0.30 * radio, -0.20 * radio, u, HAKU)
        huella(cr, 0.30 * radio, -0.20 * radio, u, SUKI)
        huella(cr, 0, 0.30 * radio, u, KUMI, blanco=True)
    cr.restore()


def _ovalo(cr, cx, cy, rx, ry, ang=0.0, estrecho=0.0, n=36):
    """Óvalo; `estrecho` afina su parte de arriba (la almohadilla)."""
    for i in range(n):
        t = 2 * math.pi * i / n
        x, y = rx * math.cos(t), ry * math.sin(t)
        if y < 0:
            x *= 1 - estrecho * (-y / ry)
        px = cx + x * math.cos(ang) - y * math.sin(ang)
        py = cy + x * math.sin(ang) + y * math.cos(ang)
        if i == 0:
            cr.move_to(px, py)
        else:
            cr.line_to(px, py)
    cr.close_path()


def huella(cr, x, y, u, color, blanco=False):
    """Huella de gato de ancho u centrada en (x, y): almohadilla y cuatro dedos."""
    cr.set_source_rgb(*color)
    _ovalo(cr, x, y + 0.17 * u, 0.30 * u, 0.24 * u, estrecho=0.35)
    cr.fill()
    for dx, dy, rx, ry, ang in ((-0.37, -0.10, 0.105, 0.135, -0.45),
                                (-0.135, -0.29, 0.11, 0.145, -0.12),
                                (0.135, -0.29, 0.11, 0.145, 0.12),
                                (0.37, -0.10, 0.105, 0.135, 0.45)):
        _ovalo(cr, x + dx * u, y + dy * u, rx * u, ry * u, ang)
        cr.fill()
    if blanco:
        # Kumi es gris con blanco: la parte baja de la almohadilla, blanca.
        cr.save()
        cr.rectangle(x - u, y + 0.22 * u, 2 * u, u)
        cr.clip()
        cr.set_source_rgb(*KUMI_BLANCO)
        _ovalo(cr, x, y + 0.17 * u, 0.30 * u, 0.24 * u, estrecho=0.35)
        cr.fill()
        cr.restore()


def icono(tam):
    """El sello como icono de ventana (relleno de tinta, fondo transparente)."""
    import cairo
    from gi.repository import Gdk
    superficie = cairo.ImageSurface(cairo.FORMAT_ARGB32, tam, tam)
    cr = cairo.Context(superficie)
    dibujar(cr, tam / 2, tam / 2, tam / 2 - 0.5, PAPEL, texto=tam >= 128, lleno=True)
    superficie.flush()
    return Gdk.pixbuf_get_from_surface(superficie, 0, 0, tam, tam)


def _texto_en_aro(cr, radio, tam, tinta):
    texto = "KU · MI · KI · KUMIKITV · "
    cr.select_font_face("Geist Mono")
    cr.set_font_size(tam)
    cr.set_source_rgb(*tinta)
    total = len(texto)
    for i, letra in enumerate(texto):
        angulo = -math.pi / 2 + 2 * math.pi * i / total
        cr.save()
        cr.rotate(angulo + math.pi / 2)
        ext = cr.text_extents(letra)
        cr.move_to(-ext.x_advance / 2, -radio + tam / 2)
        cr.show_text(letra)
        cr.restore()


class Sello(Gtk.DrawingArea):
    """Sello estático; `estampar()` lo hace girar una sola vez (~0.5 s)."""

    def __init__(self, tam=24, texto=False, tinta=PAPEL, lleno=False):
        super().__init__()
        self.tam = tam
        self.texto = texto
        self.tinta = tinta
        self.lleno = lleno
        self._giro = 0.0
        self._inicio = None
        self.set_size_request(tam, tam)
        self.set_valign(Gtk.Align.CENTER)
        self.set_halign(Gtk.Align.CENTER)
        self.connect("draw", self._dibujar)

    def _dibujar(self, _w, cr):
        w = self.get_allocated_width()
        h = self.get_allocated_height()
        dibujar(cr, w / 2, h / 2, min(w, h) / 2 - 0.5, self.tinta, self.texto,
                self._giro, self.lleno)
        return False

    def estampar(self):
        ajustes = Gtk.Settings.get_default()
        if ajustes is not None and not ajustes.props.gtk_enable_animations:
            return
        self._inicio = time.monotonic()
        self.add_tick_callback(self._paso)

    def _paso(self, _w, _reloj):
        t = (time.monotonic() - self._inicio) * 1000 / GIRO_MS
        self._giro = 2 * math.pi * _ease(min(1.0, t))
        self.queue_draw()
        if t >= 1:
            self._giro = 0.0
            self.queue_draw()
            return GLib.SOURCE_REMOVE
        return GLib.SOURCE_CONTINUE
