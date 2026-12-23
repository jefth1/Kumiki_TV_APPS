"""Carátulas, logos y fondos: descarga acotada, caché en disco y dibujo ya escalado."""
import hashlib
import math
import os
from collections import OrderedDict
from concurrent.futures import ThreadPoolExecutor
from threading import local
from urllib.parse import urlsplit

import cairo
import requests
from gi.repository import Gdk, GdkPixbuf, GLib, Gtk, Pango, PangoCairo

import iconos
import medidas
from comun import carpeta_app
from movimiento import animar, salida

pool = ThreadPoolExecutor(max_workers=8)
imagenes = OrderedDict()    # (url, px) → pixbuf
dibujos = OrderedDict()     # (url, w, h, …) → superficie lista para pintar
MAX_IMAGENES, MAX_DIBUJOS = 180, 140
DISCO_MB = 200

LILA = (192 / 255, 173 / 255, 1)            # #C0ADFF
PAPEL = (246 / 255, 243 / 255, 239 / 255)   # #F6F3EF
FONDO = (10 / 255, 12 / 255, 32 / 255)      # #0A0C20
SUPERFICIE = (20 / 255, 23 / 255, 47 / 255)  # #14172F
REALCE = (31 / 255, 35 / 255, 68 / 255)     # #1F2344
AVISO = (1, 180 / 255, 105 / 255)           # #FFB469
# Mientras llega la carátula: los cuatro tonos del celular.
ACENTOS = ((93, 67, 97), (40, 76, 104), (79, 65, 125), (55, 75, 120))
# Iniciales de los canales sin logo.
TINTES = ((174, 132, 255), (255, 142, 92), (98, 184, 255), (98, 236, 150), (96, 226, 214),
          (255, 110, 176), (255, 196, 100))
_hilo = local()


def _disco():
    return carpeta_app(GLib.get_user_cache_dir()) / "carteles"


def _bajar(url, limite):
    """Bytes de la imagen: del disco si ya se bajó, o de internet reutilizando la conexión."""
    ruta = _disco() / hashlib.sha256(url.encode()).hexdigest()
    try:
        datos = ruta.read_bytes()
        os.utime(ruta)
        return datos
    except OSError:
        pass
    sesion = getattr(_hilo, "sesion", None)
    if sesion is None:
        sesion = _hilo.sesion = requests.Session()
        sesion.headers["User-Agent"] = "kumikiTV/1.0"
    with sesion.get(url, timeout=(4, 9), stream=True) as respuesta:
        respuesta.raise_for_status()
        partes, total = [], 0
        for parte in respuesta.iter_content(65536):
            total += len(parte)
            if total > limite:
                raise ValueError("Imagen demasiado grande")
            partes.append(parte)
    datos = b"".join(partes)
    try:
        ruta.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
        temporal = ruta.with_suffix(f".{id(partes)}.tmp")
        temporal.write_bytes(datos)
        temporal.replace(ruta)
    except OSError:
        pass
    return datos


def limpiar_disco():
    """Quita las carátulas que llevan más tiempo sin verse cuando ya ocupan demasiado."""
    try:
        archivos = sorted((a.stat().st_mtime, a.stat().st_size, a) for a in _disco().iterdir())
        sobra = sum(peso for _, peso, _ in archivos) - DISCO_MB * 1_000_000
        for _, peso, archivo in archivos:
            if sobra <= 0:
                break
            archivo.unlink()
            sobra -= peso
    except OSError:
        pass


def _descargar(url, max_px):
    if urlsplit(url).scheme != "https":
        return None
    datos = _bajar(url, 12_000_000 if max_px > 600 else 5_000_000)
    cargador = GdkPixbuf.PixbufLoader()

    def tamano(c, w, h):
        k = min(1, max_px / max(w, h, 1))
        c.set_size(max(1, int(w * k)), max(1, int(h * k)))

    cargador.connect("size-prepared", tamano)
    cargador.write(datos)
    cargador.close()
    return cargador.get_pixbuf()


def _recordar(almacen, llave, valor, limite):
    almacen[llave] = valor
    almacen.move_to_end(llave)
    while len(almacen) > limite:
        almacen.popitem(last=False)


def pedir(url, max_px, listo):
    """Entrega la imagen a listo(pixbuf). Devuelve el trabajo pendiente, o None."""
    if not isinstance(url, str) or not url.startswith("https://"):
        return None
    llave = (url, max_px)
    if llave in imagenes:
        imagenes.move_to_end(llave)
        listo(imagenes[llave])
        return None
    trabajo = pool.submit(_descargar, url, max_px)

    def entregar():
        if trabajo.cancelled() or trabajo.exception() is not None:
            return False
        pix = trabajo.result()
        if pix is not None and pix.get_width() > 0 and pix.get_height() > 0:
            _recordar(imagenes, llave, pix, MAX_IMAGENES if max_px <= 600 else MAX_IMAGENES)
            listo(pix)
        return False

    trabajo.add_done_callback(lambda _t: GLib.idle_add(entregar))
    return trabajo


def redondo(cr, x, y, w, h, r):
    r = min(r, w / 2, h / 2)
    cr.new_path()
    if r <= 0:
        cr.rectangle(x, y, w, h)
        return
    cr.arc(x + w - r, y + r, r, -math.pi / 2, 0)
    cr.arc(x + w - r, y + h - r, r, 0, math.pi / 2)
    cr.arc(x + r, y + h - r, r, math.pi / 2, math.pi)
    cr.arc(x + r, y + r, r, math.pi, 3 * math.pi / 2)
    cr.close_path()


def iniciales(nombre):
    palabras = [p for p in "".join(c if c.isalnum() else " " for c in str(nombre or "")).split()
                if p.lower() not in ("hd", "fhd", "uhd", "sd", "4k", "el", "la", "de", "tv")]
    if not palabras:
        return ""
    return (palabras[0][:2] if len(palabras) == 1 else palabras[0][0] + palabras[1][0]).upper()


class Cartel(Gtk.DrawingArea):
    """Una imagen con esquinas redondas. Mientras llega se ve un tono con su símbolo.

    tipo: «cine» recorta para llenar; «canal» muestra el logo entero sobre su loseta.
    """

    def __init__(self, source=None, width=None, height=180, radius=10, tipo="cine", max_px=420,
                 proporcion=None, simbolo="cine", filete=False):
        super().__init__()
        self.set_has_window(False)
        self.ancho, self.alto = width, height
        self.radio, self.tipo, self.max_px = radius, tipo, max_px
        self.proporcion = proporcion
        self.simbolo = simbolo
        self.filete = filete
        self.nombre = ""
        self.nota = 0.0
        self.insignia = ""
        self.url = None
        self.pix = None
        self.oculto = False     # mientras su copia viaja a otra pantalla
        self._alfa = 1.0
        self._realce = 0.0
        self._trabajo = None
        self._detener = self._detener_realce = lambda: None
        self.connect("destroy", self._cerrar)
        self.connect("draw", self._dibujar)
        self.medir()
        medidas.seguir(self)
        self.cambiar(source)

    def medir(self):
        if self.proporcion:
            self.set_size_request(-1, -1)
        else:
            self.set_size_request(medidas.e(self.ancho or 40), medidas.e(self.alto))

    # La altura sigue al ancho que le toque cuando tiene proporción fija.
    def do_get_request_mode(self):
        return (Gtk.SizeRequestMode.HEIGHT_FOR_WIDTH if self.proporcion
                else Gtk.SizeRequestMode.CONSTANT_SIZE)

    def do_get_preferred_width(self):
        if not self.proporcion:
            return Gtk.DrawingArea.do_get_preferred_width(self)
        ancho = medidas.e(self.ancho or 40)
        return ancho, ancho

    def do_get_preferred_height_for_width(self, ancho):
        if not self.proporcion:
            return Gtk.DrawingArea.do_get_preferred_height(self)
        alto = int(max(ancho, 1) * self.proporcion)
        return alto, alto

    def _cerrar(self, *_):
        self.url = None
        if self._trabajo:
            self._trabajo.cancel()

    def cambiar(self, source, nombre=None, nota=None, insignia=None):
        """Pone otra imagen; así una misma tarjeta sirve para muchos títulos."""
        if nombre is not None:
            self.nombre = nombre
        if nota is not None:
            self.nota = nota
        if insignia is not None:
            self.insignia = insignia
        if source == self.url and self.pix is not None:
            self.queue_draw()
            return
        if self._trabajo:
            self._trabajo.cancel()
            self._trabajo = None
        self._detener()
        self.url, self.pix, self._alfa = source, None, 1.0
        en_marcha = []

        def listo(pix):
            if self.url != source or source is None:
                return
            self.pix = pix
            if en_marcha:       # llegó después de pintarse: aparece con un fundido
                self._detener = animar(self, 180, self._fundir)
            self.queue_draw()

        self._trabajo = pedir(source, self.max_px, listo)
        en_marcha.append(True)
        self.queue_draw()

    def _fundir(self, t):
        self._alfa = t
        self.queue_draw()

    def realzar(self, si):
        """El cartel se acerca un poco al pasar el ratón."""
        self._detener_realce()
        desde, hasta = self._realce, 1.0 if si else 0.0

        def paso(t):
            self._realce = desde + (hasta - desde) * salida(t)
            self.queue_draw()

        self._detener_realce = animar(self, 220, paso)

    # ---------------------------------------------------------------- dibujo
    def _componer(self, cr, w, h):
        """La imagen escalada y recortada, guardada para que deslizar no la recalcule."""
        escala = max(1, int(round(cr.user_to_device_distance(1, 0)[0])))
        radio = medidas.e(self.radio)
        llave = (self.url, self.max_px, w, h, radio, self.tipo, escala)
        lista = dibujos.get(llave)
        if lista is None:
            lista = cr.get_target().create_similar(cairo.Content.COLOR_ALPHA, w, h)
            c = cairo.Context(lista)
            pw, ph = self.pix.get_width(), self.pix.get_height()
            if self.tipo == "canal":
                k = min(w * 0.82 / pw, h * 0.76 / ph)
            else:
                k = max(w / pw, h / ph)
                redondo(c, 0, 0, w, h, radio)
                c.clip()
            c.translate((w - pw * k) / 2, (h - ph * k) / 2)
            c.scale(k, k)
            Gdk.cairo_set_source_pixbuf(c, self.pix, 0, 0)
            c.get_source().set_filter(cairo.FILTER_GOOD)
            c.paint()
            _recordar(dibujos, llave, lista, MAX_DIBUJOS)
        else:
            dibujos.move_to_end(llave)
        return lista

    def _loseta(self, cr, w, h):
        canal = self.tipo == "canal"
        cambio = sum(map(ord, self.nombre or str(self.url or "")))
        inicio = REALCE if canal else tuple(c / 255 for c in ACENTOS[cambio % 4])
        grad = cairo.LinearGradient(0, 0, w, h)
        grad.add_color_stop_rgb(0, *inicio)
        grad.add_color_stop_rgb(1, *SUPERFICIE)
        redondo(cr, 0, 0, w, h, medidas.e(self.radio))
        cr.set_source(grad)
        cr.fill()
        if self.pix and self._alfa >= 1:
            return
        letras = iniciales(self.nombre) if canal else ""
        if letras:
            letra = self.create_pango_layout(letras)
            letra.set_font_description(Pango.FontDescription(f"Geist SemiBold {h * 0.42:.0f}px"))
            ancho, alto = letra.get_pixel_size()
            cr.set_source_rgb(*(c / 255 for c in TINTES[cambio % len(TINTES)]))
            cr.move_to((w - ancho) / 2, (h - alto) / 2)
            PangoCairo.show_layout(cr, letra)
        else:
            lado = min(w, h) * (0.4 if canal else 0.22)
            cr.set_source_rgba(*LILA, 0.8)
            iconos.trazar(cr, self.simbolo, (w - lado) / 2, (h - lado) / 2, lado)

    def pintar(self, cr, w, h):
        if self.tipo == "canal" or not self.pix or self._alfa < 1:
            self._loseta(cr, w, h)
        if self.pix:
            lista = self._componer(cr, w, h)
            if self._realce > 0 and self.tipo != "canal":
                k = 1 + 0.045 * self._realce
                cr.save()
                redondo(cr, 0, 0, w, h, medidas.e(self.radio))
                cr.clip()
                cr.translate(w / 2 * (1 - k), h / 2 * (1 - k))
                cr.scale(k, k)
                cr.set_source_surface(lista)
                cr.paint_with_alpha(self._alfa)
                cr.restore()
            else:
                cr.set_source_surface(lista)
                cr.paint_with_alpha(self._alfa)

    def _dibujar(self, _w, cr):
        if self.oculto:
            return False
        w, h = max(1, self.get_allocated_width()), max(1, self.get_allocated_height())
        self.pintar(cr, w, h)
        if self.filete or self._realce > 0:
            redondo(cr, 0.75, 0.75, w - 1.5, h - 1.5, medidas.e(self.radio))
            cr.set_line_width(1.5)
            if self._realce > 0:
                cr.set_source_rgba(*LILA, 0.85 * self._realce)
            else:
                cr.set_source_rgba(*PAPEL, 0.2)
            cr.stroke()
        if self.nota:
            self._pastilla(cr, medidas.e(8), h - medidas.e(8), f"{self.nota:.1f}", True)
        if self.insignia:
            self._pastilla(cr, medidas.e(8), medidas.e(8) + medidas.e(25), self.insignia, False)
        return False

    def _pastilla(self, cr, x, abajo, texto, estrella):
        letra = self.create_pango_layout(texto)
        letra.set_font_description(
            Pango.FontDescription(f"Geist Mono SemiBold {medidas.e(14)}px"))
        ancho, alto_letra = letra.get_pixel_size()
        lado = medidas.e(14) if estrella else 0
        hueco = medidas.e(5) if estrella else 0
        alto, margen = medidas.e(25), medidas.e(9)
        redondo(cr, x, abajo - alto, ancho + lado + hueco + margen * 2, alto, alto / 2)
        cr.set_source_rgba(*FONDO, 0.9)
        cr.fill()
        if estrella:
            cr.set_source_rgb(*AVISO)
            iconos.trazar(cr, "estrella", x + margen, abajo - alto / 2 - lado / 2, lado)
        cr.set_source_rgb(*PAPEL)
        cr.move_to(x + margen + lado + hueco, abajo - alto / 2 - alto_letra / 2)
        PangoCairo.show_layout(cr, letra)
