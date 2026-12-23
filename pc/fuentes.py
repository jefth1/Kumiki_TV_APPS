"""Fuentes de kumikiTV empaquetadas con la app (Geist y Geist Mono, licencia OFL)."""
import ctypes
import os

from comun import ROOT

CARPETA = ROOT / "fuentes"
ARCHIVOS = ("Geist.ttf", "GeistMono.ttf")


def _registrar_windows(rutas):
    # Sello (cairo) dibuja con GDI; el resto del texto pasa por Pango, que en
    # Windows no ve las fuentes privadas de GDI y las necesita por su cuenta.
    agregar = ctypes.windll.gdi32.AddFontResourceExW
    listas = all(agregar(str(ruta), 0x10, 0) for ruta in rutas)  # FR_PRIVATE
    import gi
    gi.require_version("PangoCairo", "1.0")
    from gi.repository import GLib, PangoCairo
    mapa = PangoCairo.FontMap.get_default()
    try:
        return all(mapa.add_font_file(str(ruta)) for ruta in rutas) and listas
    except (AttributeError, GLib.Error):
        return False


def registrar():
    """Hace visibles las fuentes para Pango antes de crear la ventana.

    Si falla, la app sigue con la letra del sistema: interfaz.css trae respaldo.
    """
    rutas = [CARPETA / nombre for nombre in ARCHIVOS if (CARPETA / nombre).exists()]
    if not rutas:
        return False
    try:
        if os.name == "nt":
            return _registrar_windows(rutas)
        fc = ctypes.CDLL("libfontconfig.so.1")
        fc.FcConfigAppFontAddFile.argtypes = [ctypes.c_void_p, ctypes.c_char_p]
        fc.FcConfigAppFontAddFile.restype = ctypes.c_int
        return all(fc.FcConfigAppFontAddFile(None, str(ruta).encode()) for ruta in rutas)
    except (OSError, AttributeError):
        return False
