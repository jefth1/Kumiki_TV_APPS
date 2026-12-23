"""Recorre la app con el catálogo de muestra y guarda una captura de cada pantalla.

Sin abrir ventanas en el escritorio:
    broadwayd :7 &
    GDK_BACKEND=broadway BROADWAY_DISPLAY=:7 python3 pruebas/capturas.py salida/ 1280x840 [pantallas…]
"""
import json
import os
import sys
import tempfile
import time
from pathlib import Path

AQUI = Path(__file__).resolve().parent
sys.path[:0] = [str(AQUI), str(AQUI.parent)]
temporal = tempfile.TemporaryDirectory(prefix="kumikitv-capturas-")
os.environ.update(XDG_DATA_HOME=temporal.name + "/datos", XDG_CACHE_HOME=temporal.name + "/cache",
                  KUMIKITV_NO_KEYRING="1", KUMIKITV_VERSIONES="http://127.0.0.1:9/nada")
import reproductor  # noqa: E402
from gi.repository import Gdk, GLib, Gtk  # noqa: E402

import fuentes  # noqa: E402
import muestra  # noqa: E402
import sesion  # noqa: E402


class Recorrido:
    def __init__(self, carpeta, tamano, pantallas, cliente=True):
        self.carpeta = Path(carpeta)
        self.carpeta.mkdir(parents=True, exist_ok=True)
        self.datos = muestra.instalar()
        sesion.disponible = lambda: True
        sesion.cargar = lambda: {"servidor": "https://muestra.test", "usuario": "sofia", "clave": "x"}
        fuentes.registrar()
        self.v = v = reproductor.Ventana()
        v.unmaximize()
        v.resize(*[int(x) for x in tamano.split("x")])
        if cliente:
            normal = v._cargar_estado

            def cargar():
                v.statefile.parent.mkdir(parents=True, exist_ok=True)
                v.statefile.write_text(json.dumps(muestra.estado(self.datos)))
                normal()
            v._cargar_estado = cargar
        self.pantallas = pantallas
        GLib.timeout_add(200, self._activa)

    def _activa(self):
        """Broadway no activa la ventana: se simula para que se vea como en uso."""
        ventana = self.v.get_window()
        if ventana is not None and not self.v.is_active():
            evento = Gdk.Event.new(Gdk.EventType.FOCUS_CHANGE)
            evento.focus_change.window = ventana
            evento.focus_change.in_ = 1
            self.v.event(evento)
        return True

    def tomar(self):
        ventana = self.v.get_window()
        return Gdk.pixbuf_get_from_window(ventana, 0, 0, ventana.get_width(), ventana.get_height())

    def foto(self, nombre, pix=None):
        pix = pix or self.tomar()
        pix.savev(str(self.carpeta / f"{nombre}.png"), "png", [], [])
        print("captura", nombre, f"{pix.get_width()}x{pix.get_height()}", flush=True)

    def esperar(self, segundos):
        fin = time.monotonic() + segundos
        GLib.timeout_add(int(segundos * 1000), lambda: False)
        while time.monotonic() < fin:
            Gtk.main_iteration_do(True)

    def tecla(self, *nombres):
        for nombre in nombres:
            evento = Gdk.Event.new(Gdk.EventType.KEY_PRESS)
            evento.key.window = self.v.get_window()
            evento.key.keyval = Gdk.keyval_from_name(nombre)
            evento.key.send_event = 1
            foco = self.v.get_focus()
            if self.v._tecla(self.v, evento.key):
                pass
            elif nombre == "Return" and isinstance(foco, Gtk.Button):
                foco.clicked()      # una tecla inventada no trae teclado y GTK no la traduce
            else:
                self.v.activate_key(evento.key) or self.v.propagate_key_event(evento.key)
            self.esperar(0.06)

    # ---------------------------------------------------------------- pasos
    def inicio(self):
        self.v.go("Inicio")

    def envivo(self):
        self.v.go("TV en vivo")

    def teclado(self):
        self.v.go("TV en vivo")
        self.esperar(0.8)
        self.tecla("Down", "Down", "Down", "Down")

    def peliculas(self):
        self.v.go("Películas")

    def medias(self):
        self.v.go("A medias")

    def lista(self):
        self.v.go("Mi lista")

    def pelicula(self):
        self.v.go("Películas")
        self.esperar(0.8)
        self.abrir("movie", self.v.rows["movie"][3])

    def abrir(self, tipo, fila):
        """Como al pulsar la tarjeta: con el cartel que viaja, si está a la vista."""
        import componentes
        tarjetas = [w for w in self.widgets(self.v.escenario) if isinstance(w, componentes.TarjetaPoster)
                    and w.get_mapped() and getattr(w, "row", None) is fila]
        self.v.detail(tipo, fila, tarjetas[0].cartel if tarjetas else None)

    def widgets(self, raiz):
        yield raiz
        if isinstance(raiz, Gtk.Container):
            hijos = []
            raiz.forall(hijos.append)
            for hijo in hijos:
                yield from self.widgets(hijo)

    def serie(self):
        self.v.go("Series")
        self.esperar(0.8)
        self.v.detail("series", self.v.rows["series"][4])

    def buscar(self):
        self.v.search.set_text("puerto")

    # KUMIKITV_VIDEO=película.mkv: mpv de verdad, sin imagen ni sonido, para probar los controles.
    def _con_video(self):
        import mpv
        import servicio
        guion = Path(temporal.name) / "mpv"
        guion.write_text('#!/bin/sh\nexec mpv --vo=null --ao=null --loop-file=inf "$@"\n')
        guion.chmod(0o755)
        mpv.buscar_mpv = lambda: str(guion)
        servicio.Servicio.direccion = lambda *_: os.environ["KUMIKITV_VIDEO"]

    def reproductor(self):
        self._con_video()
        self.v._reproducir("movie", self.v.rows["movie"][3])
        self.esperar(1)

    def envivo_reproductor(self):
        self._con_video()
        self.v._ver_canal(self.v.rows["live"][2])
        self.esperar(1)

    def capitulo(self):
        self._con_video()
        serie = self.v.rows["series"][4]
        episodios = self.v.api.pedir("get_series_info", series_id=1)["episodes"]["2"]
        self.v._reproducir("episode", dict(episodios[1], name=episodios[1]["title"], season="2"),
                           serie=serie, temporada="2", episodios=episodios)
        self.esperar(1)
        self.v._siguiente_panel.show()

    def fin(self):
        self.v._fin_panel.show()

    def pistas(self):
        """Broadway no sabe acomodar menús: aquí solo se revisa lo que ofrecen y que cambian."""
        Gtk.Menu.popup_at_widget = lambda *_: None
        for tipo in ("audio", "sub"):
            self.v._menu_pistas(tipo)
            opciones = self.v._menu_abierto.get_children()
            print(tipo, [(o.get_label(), o.get_active()) for o in opciones])
            opciones[-1].activate()
            self.esperar(0.4)
            print("  →", [(p["lang"], p["selected"]) for p in self.v.player.tracks()
                          if p["type"] == tipo])
            self.v._menu_cerrado(None)

    def _dialogo(self, nombre, abrir):
        def tomar():
            for ventana in Gtk.Window.list_toplevels():
                if isinstance(ventana, Gtk.Dialog) and ventana.get_mapped():
                    w = ventana.get_window()
                    self.foto(f"ventana-{nombre}", Gdk.pixbuf_get_from_window(
                        w, 0, 0, w.get_width(), w.get_height()))
                    ventana.response(Gtk.ResponseType.CANCEL)
            return False

        GLib.timeout_add(700, tomar)
        abrir()

    def atajos(self):
        self._dialogo("atajos", self.v._mostrar_atajos)

    def salir(self):
        self._dialogo("salir", self.v._cerrar_sesion)

    def aviso(self):
        self.v.go("Inicio")
        self.v._version_revisada(dict(codigo=9, nombre="1.1", novedades=["Más rápida al buscar."],
                                      archivo="https://x.test/a.exe", sha256="0", tamano=1), True, True)

    def sin_conexion(self):
        self.v._sin_conexion("El servidor tardó demasiado en responder. Revisa tu internet.")

    def nada(self):
        self.v.search.set_text("zzz")

    def mis_canales(self):
        self.v.state["envivo_cat"] = "favs"
        self.v.go("TV en vivo")

    def acceso(self):
        self.v.api = None
        self.v._actualizar_chrome()
        self.v.account()

    def cuenta(self):
        self.v.go("Mi cuenta")

    # ---------------------------------------------------------------- animaciones
    def secuencia(self, nombre, segundos, cada=0.1):
        """Varias fotos seguidas de una animación: nombre-000, nombre-100…"""
        inicio, n, tomas = time.monotonic(), 0, []
        while time.monotonic() - inicio < segundos:
            self.esperar(max(0.001, inicio + n * cada - time.monotonic()))
            tomas.append((int((time.monotonic() - inicio) * 1000), self.tomar()))
            n += 1
        for ms, pix in tomas:       # guardar es lento: al final, para no estorbar la animación
            self.foto(f"{nombre}-{ms:04d}", pix)

    def recorrer(self):
        if self.pantallas[0] == "arranque":
            self.esperar(0.05)
            self.secuencia("arranque", 3.2, 0.13)
            self.pantallas.pop(0)
        else:
            self.esperar(3.6)
        for nombre in self.pantallas:
            if ">" in nombre:       # «peliculas>pelicula»: el paso de una a otra, cuadro por cuadro
                antes, nombre = nombre.split(">")
                getattr(self, antes)()
                self.esperar(1.2)
                getattr(self, nombre)()
                self.secuencia(f"{antes}-{nombre}", 0.7, 0.05)
                continue
            getattr(self, nombre)()
            self.esperar(1.6)
            self.foto(nombre)
        self.v.destroy()


if __name__ == "__main__":
    todas = ["inicio", "envivo", "teclado", "peliculas", "medias", "lista", "pelicula", "serie",
             "buscar", "cuenta"]
    Recorrido(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else "1280x840",
              sys.argv[3:] or todas, cliente=not os.getenv("KUMIKITV_NUEVO")).recorrer()
