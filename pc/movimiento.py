"""Movimiento de la app: curvas, animaciones cortas y desplazamiento suave.

Todo pasa por el reloj de cuadros de GTK y se apaga si el sistema pide menos movimiento.
"""
import math

from gi.repository import Gdk, Gtk


def activas():
    ajustes = Gtk.Settings.get_default()
    return ajustes is None or bool(ajustes.props.gtk_enable_animations)


def salida(t):
    """Arranca rápido y llega despacio."""
    return 1.0 if t >= 1 else 1 - 2 ** (-10 * t)


def vaiven(t):
    """Suave al salir y al llegar: para lo que viaja por la pantalla."""
    return 4 * t ** 3 if t < 0.5 else 1 - (2 - 2 * t) ** 3 / 2


def tramo(t, desde, hasta):
    """La parte de una animación que va de `desde` a `hasta`, de 0 a 1."""
    return max(0.0, min(1.0, (t - desde) / (hasta - desde)))


def animar(widget, ms, paso, al_final=None):
    """Llama paso(t) con t de 0 a 1 en cada cuadro. Devuelve una función que la detiene."""
    if ms <= 0 or not activas() or not widget.get_mapped():
        paso(1.0)
        if al_final:
            al_final()
        return lambda: None
    inicio = []
    estado = {"id": None}

    def cuadro(_w, reloj):
        ahora = reloj.get_frame_time()
        if not inicio:
            inicio.append(ahora)
        t = min(1.0, (ahora - inicio[0]) / (ms * 1000))
        if t >= 1:
            estado["id"] = None
        paso(t)
        if t >= 1 and al_final:
            al_final()
        return t < 1

    estado["id"] = widget.add_tick_callback(cuadro)

    def detener():
        if estado["id"] is not None:
            widget.remove_tick_callback(estado["id"])
            estado["id"] = None

    return detener


class Desplazamiento:
    """La rueda del ratón y el foco mueven la lista con inercia, sin saltos.

    El panel táctil ya llega fino desde el sistema y se deja como viene.
    """

    MUESCA = 116        # px por muesca de la rueda
    TAU = 0.075         # segundos en recorrer dos tercios de lo que falta

    def __init__(self, scroll, horizontal=False, al_mover=None):
        self.scroll = scroll
        self.adj = scroll.get_hadjustment() if horizontal else scroll.get_vadjustment()
        self.al_mover = al_mover
        self.destino = None
        self._tick = None
        self._antes = 0
        if not horizontal:
            scroll.connect("scroll-event", self._rueda)
        scroll.connect("button-press-event", lambda *_: self.parar())
        scroll.connect("destroy", lambda *_: self.parar())

    def _rueda(self, _w, evento):
        if evento.state & Gdk.ModifierType.SHIFT_MASK:
            return False
        muescas = 0
        if evento.direction == Gdk.ScrollDirection.UP:
            muescas = -1
        elif evento.direction == Gdk.ScrollDirection.DOWN:
            muescas = 1
        elif evento.direction == Gdk.ScrollDirection.SMOOTH:
            _ok, _dx, dy = evento.get_scroll_deltas()
            aparato = evento.get_source_device()
            raton = aparato is None or aparato.get_source() == Gdk.InputSource.MOUSE
            if not raton or not dy:
                self.parar()
                return False
            muescas = dy
        if not muescas:
            return False
        import medidas
        base = self.destino if self.destino is not None else self.adj.get_value()
        self.ir(base + muescas * self.MUESCA * medidas.factor)
        return True

    def limites(self, valor):
        tope = self.adj.get_upper() - self.adj.get_page_size()
        return max(self.adj.get_lower(), min(max(0, tope), valor))

    def ir(self, valor, suave=True):
        valor = self.limites(valor)
        if not suave or not activas() or not self.scroll.get_mapped():
            self.parar()
            self.adj.set_value(valor)
            return
        self.destino = valor
        if self._tick is None:
            self._antes = 0
            self._tick = self.scroll.add_tick_callback(self._cuadro)

    def _cuadro(self, _w, reloj):
        ahora = reloj.get_frame_time()
        dt = min(0.05, (ahora - self._antes) / 1e6) if self._antes else 1 / 60
        self._antes = ahora
        self.destino = self.limites(self.destino)
        falta = self.destino - self.adj.get_value()
        if abs(falta) < 0.6:
            self.adj.set_value(self.destino)
            self.destino = None
            self._tick = None
            return False
        self.adj.set_value(self.adj.get_value() + falta * (1 - math.exp(-dt / self.TAU)))
        return True

    def parar(self):
        self.destino = None
        if self._tick is not None:
            self.scroll.remove_tick_callback(self._tick)
            self._tick = None
        return False

    def mostrar(self, inicio, largo, holgura=0, suave=True):
        """Desplaza lo justo para que se vea el tramo pedido."""
        ahora = self.destino if self.destino is not None else self.adj.get_value()
        pagina = self.adj.get_page_size()
        if inicio - holgura < ahora:
            self.ir(inicio - holgura, suave)
        elif inicio + largo + holgura > ahora + pagina:
            self.ir(inicio + largo + holgura - pagina, suave)
