"""Fuentes de kumikiTV empaquetadas con la app (Geist y Geist Mono, licencia OFL)."""
import ctypes
import os

from comun import ROOT

CARPETA = ROOT / "fuentes"
ARCHIVOS = ("Geist.ttf", "GeistMono.ttf")


def registrar():
    """Hace visibles las fuentes para Pango antes de crear la ventana.

    Si falla, la app sigue con la letra del sistema: interfaz.css trae respaldo.
    """
    rutas = [CARPETA / nombre for nombre in ARCHIVOS if (CARPETA / nombre).exists()]
    if not rutas:
        return False
    try:
        if os.name == "nt":
            agregar = ctypes.windll.gdi32.AddFontResourceExW
            return all(agregar(str(ruta), 0x10, 0) for ruta in rutas)  # FR_PRIVATE
        fc = ctypes.CDLL("libfontconfig.so.1")
        fc.FcConfigAppFontAddFile.argtypes = [ctypes.c_void_p, ctypes.c_char_p]
        fc.FcConfigAppFontAddFile.restype = ctypes.c_int
        return all(fc.FcConfigAppFontAddFile(None, str(ruta).encode()) for ruta in rutas)
    except (OSError, AttributeError):
        return False
