"""Medidas que crecen con la ventana: se diseñan a 840 px de alto y se leen a 3 m en una TV."""
from weakref import WeakSet

ALTO_DISENO = 840
factor = 1.0
_vivos = WeakSet()  # widgets con medir(): se reacomodan cuando cambia la escala


def e(px):
    """Medida de diseño en píxeles de esta ventana."""
    return int(round(px * factor))


def seguir(widget):
    _vivos.add(widget)


def poner(nuevo):
    global factor
    factor = nuevo
    for widget in list(_vivos):
        widget.medir()
