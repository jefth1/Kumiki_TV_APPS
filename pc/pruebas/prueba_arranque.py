"""Lo que pasa al abrir la app cuando algo tarda o falla.

    broadwayd :7 &
    GDK_BACKEND=broadway BROADWAY_DISPLAY=:7 python3 pruebas/prueba_arranque.py caso
"""
import sys
import tempfile
import time

import capturas
import servicio
from gi.repository import Gtk

import componentes

fallas = []


def revisar(bien, texto):
    print(("  bien   " if bien else "  FALLA  ") + texto, flush=True)
    if not bien:
        fallas.append(texto)


class Arranque(capturas.Recorrido):
    def __init__(self, carpeta, tarda=0, falla=None):
        """`falla`: qué responde el proveedor mal; se arregla poniendo self.falla = None."""
        super().__init__(carpeta, "1280x840", [], cliente=False)
        self.falla = falla
        normal = servicio.Servicio.pedir

        def pedir(api, accion=None, **op):
            if accion and accion.startswith("get_") and "epg" not in accion:
                time.sleep(tarda)
            if self.falla and self.falla(accion):
                raise ValueError(self.falla(accion))
            return normal(api, accion, **op)

        servicio.Servicio.pedir = pedir

    def textos(self):
        return [w.get_text() for w in self.widgets(self.v) if isinstance(w, Gtk.Label) and w.get_mapped()]

    def carteles(self):
        return sum(isinstance(w, componentes.TarjetaPoster) for w in self.widgets(self.v.escenario))

    def pulsar(self, texto):
        for w in self.widgets(self.v.escenario):
            if isinstance(w, Gtk.Button) and any(isinstance(h, Gtk.Label) and h.get_text() == texto
                                                 for h in self.widgets(w)):
                w.clicked()
                return True
        return False


def lento(carpeta):
    a = Arranque(carpeta, tarda=2.2)
    a.esperar(2.4)
    revisar("¿Qué quieres ver?" in a.textos() and not a.carteles(), "Inicio se abre sin esperar al catálogo")
    a.esperar(2.6)
    revisar(a.carteles() > 5, f"y se llena cuando llega ({a.carteles()} carátulas)")


def lento_en_otra(carpeta):
    a = Arranque(carpeta, tarda=2.2)
    a.esperar(2.4)
    a.v.go("Series")
    a.esperar(2.8)
    revisar(a.v.tab_actual == "Series" and a.carteles() > 5, "también si ya te fuiste a otra sección")


def sin_catalogo(carpeta):
    a = Arranque(carpeta, falla=lambda accion: "El proveedor no entregó el catálogo completo."
                 if accion and accion.startswith("get_") else None)
    a.esperar(4)
    revisar(any("no entregó" in t for t in a.textos()), "si el catálogo falla, lo dice")
    a.falla = None
    revisar(a.pulsar("Reintentar"), "hay un botón para reintentar")
    a.esperar(2)
    revisar(a.carteles() > 5, "y al reintentar carga")


def sin_internet(carpeta):
    a = Arranque(carpeta, falla=lambda _a: "El proveedor tardó demasiado en responder.")
    a.esperar(3)
    revisar("No pudimos conectar" in a.textos(), "sin internet no se pide la cuenta de nuevo")
    a.falla = None
    a.pulsar("Reintentar")
    a.esperar(3.5)
    revisar(a.v.tab_actual == "Inicio" and a.carteles() > 5, "al reintentar entra a Inicio")


CASOS = {f.__name__: f for f in (lento, lento_en_otra, sin_catalogo, sin_internet)}

if __name__ == "__main__":
    if sys.argv[1:2] not in [[c] for c in CASOS]:
        sys.exit("Casos, uno por vez: " + ", ".join(CASOS))
    with tempfile.TemporaryDirectory() as fotos:
        CASOS[sys.argv[1]](fotos)
    print(f"\n{len(fallas)} fallas" if fallas else "\nTodo bien")
    sys.exit(bool(fallas))
