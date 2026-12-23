"""Listas y rejillas largas: solo existen las tarjetas que se ven, y se reutilizan al deslizar.

Así da lo mismo tener 30 títulos que 12 mil.
"""
from gi.repository import GLib, Gtk

import medidas
from movimiento import Desplazamiento


class RejillaVirtual(Gtk.ScrolledWindow):
    """`crear()` hace una tarjeta vacía; `llenar(tarjeta, dato, indice)` la usa para ese dato.

    `medir(ancho)` devuelve (columnas, alto de cada tarjeta). La tarjeta puede traer `.foco`:
    el widget que recibe el teclado (si no, ella misma).
    """

    por_acomodar = set()    # las que todavía no ponen sus tarjetas en su lugar

    def __init__(self, crear, llenar, medir, hueco=(0, 0), margen=(0, 0, 0, 0), al_mover=None):
        super().__init__()
        self.por_acomodar.add(self)
        self.connect("destroy", lambda *_: self.por_acomodar.discard(self))
        self.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)
        self.set_can_focus(False)
        self.get_style_context().add_class("lista")
        self._crear, self._llenar, self._medir = crear, llenar, medir
        self._hueco, self._margen = hueco, margen
        self.al_mover = al_mover
        self.datos = []
        self.indice = 0
        self.columnas = 1
        self._celdas = {}
        self._libres = []
        self._ancho = 0
        self._alto_celda = self._ancho_celda = 1
        self._pendiente = None
        self.lienzo = Gtk.Layout()
        self.lienzo.set_can_focus(False)
        self.add(self.lienzo)
        self.desplazar = Desplazamiento(self)
        self.lienzo.connect("size-allocate", self._ancho_nuevo)
        self.get_vadjustment().connect("value-changed", self._movida)
        self.show_all()

    # ---------------------------------------------------------------- datos
    def poner(self, datos, valor=0, indice=0):
        """Cambia todo el contenido; `valor` es la posición de la barra al empezar."""
        self.datos = datos
        self.indice = max(0, min(indice, len(datos) - 1))
        for i in list(self._celdas):
            self._soltar(i)
        self.desplazar.parar()
        self._valor_inicial = valor
        if self._ancho > 1:
            self._reacomodar()
        else:
            self.lienzo.queue_resize()

    def refrescar(self):
        """Vuelve a llenar lo que se ve, sin moverlo (por ejemplo, al llegar la guía)."""
        for i, celda in self._celdas.items():
            self._llenar(celda, self.datos[i], i)

    def visibles(self):
        """Pares (índice, tarjeta) que están a la vista."""
        primero, ultimo = self._rango(0)
        return [(i, c) for i, c in sorted(self._celdas.items()) if primero <= i <= ultimo]

    # ---------------------------------------------------------------- medidas
    def _e(self, lista):
        return [medidas.e(x) for x in lista]

    def _ancho_nuevo(self, _w, asignado):
        if asignado.width != self._ancho and asignado.width > 1:
            self._ancho = asignado.width
            # Fuera del reparto de espacio de GTK: aquí todavía no se pueden mover hijos.
            if self._pendiente is None:
                self._pendiente = GLib.idle_add(self._reacomodar, priority=GLib.PRIORITY_HIGH_IDLE)

    def _reacomodar(self):
        self._pendiente = None
        if self.lienzo is None or not self.get_child():
            return False
        self.por_acomodar.discard(self)
        izq, arriba, der, abajo = self._e(self._margen)
        hueco_x, hueco_y = self._e(self._hueco)
        util = max(1, self._ancho - izq - der)
        self.columnas, self._alto_celda = self._medir(util)
        self._ancho_celda = (util - hueco_x * (self.columnas - 1)) // self.columnas
        filas = -(-len(self.datos) // self.columnas)
        alto = arriba + abajo + max(0, filas * (self._alto_celda + hueco_y) - hueco_y)
        self.lienzo.set_size(self._ancho, alto)
        adj = self.get_vadjustment()
        if getattr(self, "_valor_inicial", None) is not None:
            adj.configure(0, 0, max(alto, adj.get_page_size()), adj.get_step_increment(),
                          adj.get_page_increment(), adj.get_page_size())
            self.desplazar.ir(self._valor_inicial, suave=False)
            self._valor_inicial = None
        for i, celda in self._celdas.items():
            self._dimensionar(celda)
            self.lienzo.move(celda, *self._lugar(i))
        self._acomodar()
        return False

    def _lugar(self, i):
        izq, arriba, _der, _abajo = self._e(self._margen)
        hueco_x, hueco_y = self._e(self._hueco)
        fila, columna = divmod(i, self.columnas)
        return (izq + columna * (self._ancho_celda + hueco_x),
                arriba + fila * (self._alto_celda + hueco_y))

    def _rango(self, extra=1):
        adj = self.get_vadjustment()
        arriba = medidas.e(self._margen[1])
        paso = self._alto_celda + medidas.e(self._hueco[1])
        primera = max(0, int((adj.get_value() - arriba) // paso) - extra)
        ultima = int((adj.get_value() + adj.get_page_size() - arriba) // paso) + extra
        return (primera * self.columnas,
                min(len(self.datos), (ultima + 1) * self.columnas) - 1)

    # ---------------------------------------------------------------- tarjetas
    def _movida(self, _adj):
        self._acomodar()
        if self.al_mover:
            self.al_mover()

    def _acomodar(self):
        if self._ancho <= 1 or self._pendiente is not None:
            return
        primero, ultimo = self._rango()
        for i in [i for i in self._celdas if not primero <= i <= ultimo]:
            if not self._foco_de(self._celdas[i]).has_focus():
                self._soltar(i)
        for i in range(primero, ultimo + 1):
            if i not in self._celdas:
                self._ocupar(i)

    def _ocupar(self, i):
        lugar = self._lugar(i)
        if self._libres:
            celda = self._libres.pop()
            self.lienzo.move(celda, *lugar)
        else:
            celda = self._crear()
            self.lienzo.put(celda, *lugar)
        self._dimensionar(celda)
        celda.indice = i
        self._llenar(celda, self.datos[i], i)
        self._celdas[i] = celda
        celda.show()
        return celda

    def _dimensionar(self, celda):
        celda.set_size_request(self._ancho_celda, self._alto_celda)
        if hasattr(celda, "al_medir"):
            celda.al_medir(self._ancho_celda)

    def _soltar(self, i):
        celda = self._celdas.pop(i)
        celda.hide()
        self._libres.append(celda)

    @staticmethod
    def _foco_de(celda):
        return getattr(celda, "foco", celda)

    # ---------------------------------------------------------------- teclado
    def tiene_foco(self):
        foco = self.get_toplevel().get_focus() if self.get_toplevel().is_toplevel() else None
        return foco is not None and foco.is_ancestor(self)

    def enfocar(self, i, suave=True):
        if not self.datos:
            return False
        i = max(0, min(len(self.datos) - 1, i))
        self.indice = i
        celda = self._celdas.get(i) or self._ocupar(i)
        _x, y = self._lugar(i)
        lejos = abs(y - self.get_vadjustment().get_value()) > 3 * self.get_vadjustment().get_page_size()
        self.desplazar.mostrar(y, self._alto_celda, medidas.e(self._margen[1]) or self._alto_celda,
                               suave and not lejos)
        self._foco_de(celda).grab_focus()
        return True

    def pagina(self):
        """Cuántas filas enteras caben."""
        paso = self._alto_celda + medidas.e(self._hueco[1])
        return max(1, int(self.get_vadjustment().get_page_size() // paso) - 1)

    def tecla(self, nombre):
        """Mueve el foco. Devuelve False si la tecla ya se sale por esa orilla."""
        foco = self.get_toplevel().get_focus()
        actual = next((i for i, c in self._celdas.items()
                       if foco is not None and (foco is self._foco_de(c) or foco.is_ancestor(c))),
                      self.indice)
        n = self.columnas
        ultimo = len(self.datos) - 1
        if nombre == "Left":
            return actual % n > 0 and self.enfocar(actual - 1)
        if nombre == "Right":
            return actual % n < n - 1 and actual < ultimo and self.enfocar(actual + 1)
        if nombre == "Up":
            return actual >= n and self.enfocar(actual - n)
        if nombre == "Down":
            if actual // n < ultimo // n:
                self.enfocar(min(ultimo, actual + n))
            return True
        destino = {"Page_Up": actual - n * self.pagina(), "Page_Down": actual + n * self.pagina(),
                   "Home": 0, "End": ultimo}.get(nombre)
        return destino is not None and self.enfocar(destino)
