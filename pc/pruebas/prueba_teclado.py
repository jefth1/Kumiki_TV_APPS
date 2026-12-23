"""Recorre la app solo con el teclado y revisa que siempre se vea dónde estás.

    broadwayd :7 &
    GDK_BACKEND=broadway BROADWAY_DISPLAY=:7 python3 pruebas/prueba_teclado.py [1280x840]
"""
import sys
import tempfile

import capturas
from gi.repository import Gtk

fallas = []


def revisar(bien, texto):
    print(("  bien   " if bien else "  FALLA  ") + texto, flush=True)
    if not bien:
        fallas.append(texto)


class Teclado(capturas.Recorrido):
    def foco(self):
        return self.v.get_focus()

    def describir(self, w):
        if w is None:
            return "nada"
        textos = [h.get_text() for h in self.widgets(w) if isinstance(h, Gtk.Label) and h.get_text()]
        return f"{type(w).__name__} «{' · '.join(textos)[:60] or w.get_tooltip_text() or ''}»"

    def a_la_vista(self, donde):
        """El foco existe y su centro cae dentro de la ventana y de cada lista que lo contiene."""
        self.esperar(0.35)
        w = self.foco()
        bien = w is not None and w.get_mapped()
        padre = w.get_parent() if bien else None
        while bien and padre is not None:
            if isinstance(padre, (Gtk.ScrolledWindow, Gtk.Window)):
                punto = w.translate_coordinates(padre, w.get_allocated_width() // 2,
                                                w.get_allocated_height() // 2)
                bien = (punto is not None and 0 <= punto[0] <= padre.get_allocated_width()
                        and 0 <= punto[1] <= padre.get_allocated_height())
            padre = padre.get_parent()
        revisar(bien, f"{donde}: foco a la vista en {self.describir(w)}")
        return w

    def probar(self):
        v = self.v
        self.esperar(3.5)
        self.tecla("Down")
        self.a_la_vista("Inicio, primera flecha")
        for veces, tecla in ((3, "Right"), (1, "Down"), (4, "Right"), (1, "Down"), (6, "Right"),
                             (2, "Down"), (8, "Up")):
            self.tecla(*[tecla] * veces)
            self.a_la_vista(f"Inicio, {tecla} ×{veces}")
        barra = v._barra_actual()
        revisar(self.foco().is_ancestor(barra), "subiendo se llega a la barra")

        self.tecla("Right", "Return")
        self.esperar(0.6)
        revisar(v.tab_actual == "TV en vivo", "la barra abre TV en vivo")
        self.tecla("Down")
        self.a_la_vista("TV en vivo, entrar a la lista")
        self.tecla(*["Down"] * 12)
        fila = self.a_la_vista("TV en vivo, Down ×12")
        antes = len(v._mis_canales())
        self.tecla("f")
        revisar(abs(len(v._mis_canales()) - antes) == 1, "F guarda o quita el canal")
        self.tecla("f", "Page_Down", "Page_Down", "End")
        self.a_la_vista("TV en vivo, hasta el final")
        self.tecla("Left")
        self.a_la_vista("TV en vivo, a las categorías")
        self.tecla("Down", "Down", "Return")
        self.esperar(0.5)
        revisar(v.state["envivo_cat"] not in ("all", "mis"), "Enter cambia de categoría")
        self.a_la_vista("TV en vivo, otra categoría")
        revisar(fila is not None, "la fila enfocada existe")

        v.go("Películas")
        self.esperar(0.8)
        self.tecla("Down", "Right", "Right", "Down", "Down", "Down")
        self.a_la_vista("Películas, bajando")
        titulo = self.foco().titulo.get_text()
        self.tecla("Return")
        self.esperar(1)
        revisar(bool(v._detalle_actual), f"Enter abre la ficha de «{titulo}»")
        self.a_la_vista("Ficha, al abrir")
        for _ in range(4):
            self.tecla("Down")
        self.a_la_vista("Ficha, bajando")
        self.tecla("Escape")
        self.esperar(0.9)
        revisar(not v._detalle_actual and v.tab_actual == "Películas", "Esc cierra la ficha")
        w = self.a_la_vista("Películas, de regreso")
        revisar(getattr(w, "titulo", None) is not None and w.titulo.get_text() == titulo,
                "el foco vuelve a la misma película")
        self.tecla(*["Up"] * 6)
        self.a_la_vista("Películas, arriba")

        v.search.grab_focus()
        v.search.set_text("puerto")
        self.esperar(1.2)
        self.tecla("Down")
        self.a_la_vista("Búsqueda, primera flecha")
        self.tecla("Down", "Right", "Right", "Down")
        self.a_la_vista("Búsqueda, entre tiras")
        self.tecla("Escape")
        self.esperar(0.6)
        revisar(v.tab_actual == "Películas" and not v.search.get_text(), "Esc limpia la búsqueda")

        v.detail("series", v.rows["series"][4])
        self.esperar(1)
        self.tecla("Down", "Down", "Down", "Down", "Down")
        self.a_la_vista("Serie, capítulos")
        self.tecla("Escape")
        self.esperar(0.6)

        self.aviso()
        v.go("Inicio")
        self.esperar(0.8)
        self.tecla("Down", *["Up"] * 6)
        self.tecla("Down")
        revisar(self.foco() is v._aviso_boton, "se llega al botón «Actualizar» con flechas")
        self.tecla("Down")
        self.a_la_vista("debajo del aviso")
        v.go("Mi cuenta")
        self.esperar(0.6)
        self.tecla("Down", *["Down"] * 4)
        self.a_la_vista("Tu cuenta")

        v.go("Inicio")
        self.esperar(0.6)
        import servicio
        servicio.Servicio.direccion = lambda *_: "/no/existe.mkv"
        v._reproducir("movie", v.rows["movie"][3], volver=lambda: v.go("Inicio"))
        self.esperar(2.5)
        revisar(v._fin_panel.get_visible(), "una película que no abre lo explica: "
                + v._fin_texto.get_text())
        self.a_la_vista("Reproductor, no se pudo")
        self.tecla("Right")
        self.a_la_vista("Reproductor, flecha a la derecha")
        self.tecla("Return")
        self.esperar(0.8)
        revisar(not v._en_reproductor and v.tab_actual == "Inicio", "Enter en «Volver» regresa")
        self.a_la_vista("Inicio, después del reproductor")
        v.destroy()


if __name__ == "__main__":
    with tempfile.TemporaryDirectory() as fotos:
        Teclado(fotos, sys.argv[1] if len(sys.argv) > 1 else "1280x840", []).probar()
    print(f"\n{len(fallas)} fallas" if fallas else "\nTodo bien")
    sys.exit(bool(fallas))
