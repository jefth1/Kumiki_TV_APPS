"""El armazón de la ventana: barra, escena, bienvenida y cambios de pantalla.

Las pantallas no se animan widget por widget: se toma una foto de la que sale y otra de la que
entra, y lo que se mueve son las fotos. Por eso cambiar de sección va fluido aunque tenga
cientos de carátulas.
"""
import time

import cairo
from gi.repository import Gdk, GLib, Gtk, Pango, PangoCairo

import escena
import medidas
from carteles import Cartel, redondo
from componentes import (Pestanas, boton_icono, caja, clases, entera, etiqueta, icono, meter,
                         poner_clase, sin_autodesplazar)
from escena import FONDO, Marca, Noche, Reloj, pintar_marca
from medidas import e
from movimiento import Desplazamiento, activas, animar, salida, tramo, vaiven
from virtual import RejillaVirtual

ALTO_BANDA, ALTO_BANDA_COMPACTA = 150, 104
MARGEN = 40
MS = {"vista": 300, "zona": 260, "fundido": 180, "entrada": 340, "ficha": 340, "volver": 320,
      "telon": 900}
ENTRADA_MS = 1000
MARCA_GRANDE = 2.1
MUTED = (185 / 255, 186 / 255, 208 / 255)     # #B9BAD0
SECCIONES = {"Películas": "Películas y series", "Series": "Películas y series",
             "A medias": "Películas y series", "Mi lista": "Películas y series"}


# ------------------------------------------------------------------ fondos
class FondoNoche:
    """La escena en la cabecera. Sigue por detrás de la barra de título."""

    def __init__(self, ventana):
        self.ventana = ventana

    def medidas(self, w):
        barra = self.ventana.alto_barra()
        alto = barra + self.ventana.alto_banda()
        return alto, escena.banda(w, alto, barra)

    def pintar(self, cr, w):
        alto, enc = self.medidas(w)
        self.ventana.noche.pintar(cr, w, alto, enc)


class FondoCompleto:
    """La escena en toda la ventana: bienvenida, conexión y acceso."""

    def __init__(self, ventana, techo=1.0):
        self.ventana, self.techo = ventana, techo

    def medidas(self, w):
        alto = self.ventana.alto_barra() + self.ventana.escenario.get_allocated_height()
        return alto, escena.completa(w, alto, techo=self.techo)

    def pintar(self, cr, w):
        alto, enc = self.medidas(w)
        self.ventana.noche.pintar(cr, w, alto, enc)


# ------------------------------------------------------------------ escenario
class Escenario(Gtk.Box):
    """Lo que va debajo de la barra. Pinta el fondo y anima el paso de una pantalla a otra.

    vista    otra sección: el título se funde sobre la escena y lo demás sube.
    zona     otra pestaña de la misma sección: solo se mueve la lista.
    fundido  el mismo lugar con otro contenido (otra categoría, o ya llegaron los datos).
    entrada  al volver del reproductor: aparece desde la noche.
    ficha    una pantalla sobre la otra, con el cartel que viaja a su nuevo lugar.
    telon    la bienvenida se recoge hasta ser la cabecera.
    """

    def __init__(self, ventana):
        super().__init__(orientation=Gtk.Orientation.VERTICAL)
        self.ventana = ventana
        self.fondo = None
        self.cambio = None
        self._foto_directa = False
        self._detener = lambda: None
        self.connect("draw", self._dibujar)

    def medida(self):
        return self.get_allocated_width(), self.get_allocated_height()

    # ------------------------------------------------------------ fotos
    def _foto(self, directa):
        foto = self.get_window().create_similar_surface(cairo.Content.COLOR, *self.medida())
        antes, self._foto_directa = self._foto_directa, directa
        try:
            self.draw(cairo.Context(foto))
        finally:
            self._foto_directa = antes
        return foto

    def preparar(self, tipo, heroe=None):
        """Se llama antes de quitar la pantalla actual. `heroe`: el cartel que viaja."""
        actual = self.cambio
        if actual and tipo:
            if actual["nueva"] is None:
                return      # la pantalla anterior ni se alcanzó a ver: sirve la foto que ya hay
            if actual["tipo"] == "telon" and tipo == "fundido":
                actual["otra_foto"] = True
                return
        if not tipo or not activas() or not self.get_mapped() or min(self.medida()) < 2:
            self.terminar()
            if tipo == "telon":
                self.ventana.telon_abierto()
            return
        cambio = {"tipo": tipo, "medida": self.medida(), "vieja": None, "nueva": None, "t": 0.0,
                  "espera": 0, "fondo": self.fondo, "desde": None, "hasta": None, "llega": None}
        if heroe is not None and heroe.pix is not None and heroe.get_mapped():
            cambio["desde"], cambio["cartel"] = self.zona(heroe), heroe.url
            heroe.oculto = True
        if tipo != "entrada":
            cambio["vieja"] = self._foto(False)
        self.terminar()
        self.cambio = cambio
        if tipo == "telon":
            self.ventana.telon_empieza()

    def zona(self, widget):
        punto = widget.translate_coordinates(self, 0, 0)
        return (*punto, widget.get_allocated_width(), widget.get_allocated_height()) if punto else None

    def terminar(self):
        self._detener()
        self._detener = lambda: None
        cambio, self.cambio = self.cambio, None
        if cambio:
            if cambio["llega"] is not None:
                cambio["llega"].oculto = False
            self.queue_draw()
            self.ventana.repintar_barra()
            if cambio["tipo"] == "telon":
                self.ventana.telon_abierto()

    def _empezar(self, cambio):
        if cambio["desde"]:
            llega = self.ventana.cartel_que_llega(cambio["cartel"])
            if llega is not None:
                cambio["hasta"], cambio["llega"] = self.zona(llega), llega
                llega.oculto = True
        cambio["nueva"] = self._foto(True)

        def paso(t):
            if cambio["tipo"] == "telon" and cambio["t"] < 0.38 <= t:
                cambio["otra_foto"] = True      # para entonces ya llegaron casi todas las carátulas
            cambio["t"] = t
            self.queue_draw()
            if cambio["tipo"] == "telon" or cambio["fondo"] is not self.fondo:
                self.ventana.repintar_barra()

        self._detener = animar(self, MS[cambio["tipo"]], paso,
                               lambda: self.cambio is cambio and self.terminar())

    # ------------------------------------------------------------ dibujo
    def _dibujar(self, _w, cr):
        w, h = self.medida()
        cambio = self.cambio
        if cambio and not self._foto_directa:
            if cambio["medida"] != (w, h):
                self.terminar()         # cambió el tamaño de la ventana: ya no sirven las fotos
            elif cambio["nueva"] is None:
                # Las listas acomodan sus tarjetas un instante después: se les espera un cuadro.
                if cambio["espera"] < 6 and any(r.get_mapped() for r in RejillaVirtual.por_acomodar):
                    cambio["espera"] += 1
                    GLib.idle_add(lambda: self.queue_draw() and False)
                else:
                    self._empezar(cambio)
            elif cambio.pop("otra_foto", False):
                cambio["nueva"] = self._foto(True)
            if self.cambio:
                getattr(self, "_" + {"volver": "ficha", "zona": "vista", "fundido": "vista",
                                     "entrada": "vista"}.get(cambio["tipo"], cambio["tipo"]))(
                    cr, w, h, cambio)
                return True
        self._fondo(cr, w)
        return False

    def _fondo(self, cr, w):
        cr.set_source_rgb(*FONDO)
        cr.paint()
        cr.save()
        cr.translate(0, -self.ventana.alto_barra())
        if self.fondo is not None:
            self.fondo.pintar(cr, w)
        self.ventana.pintar_bienvenida(cr, w)
        cr.restore()

    def _vista(self, cr, w, h, c):
        """La escena se queda quieta; lo de abajo sube y aparece."""
        t, vieja, nueva = c["t"], c["vieja"], c["nueva"]
        banda = self.ventana.banda
        corte = self.ventana.alto_banda() if banda.get_visible() else 0
        cr.save()
        cr.rectangle(0, 0, w, corte)
        cr.clip()
        self._fondo(cr, w)
        if c["tipo"] in ("zona", "fundido"):
            self.propagate_draw(banda, cr)
        else:
            self._relevo(cr, vieja, nueva, t)
        cr.restore()
        cr.rectangle(0, corte, w, h - corte)
        cr.clip()
        cr.set_source_rgb(*FONDO)
        cr.paint()
        sale = 1.0 if c["tipo"] == "fundido" else 0.3
        if vieja and t < sale:
            cr.set_source_surface(vieja)
            cr.paint_with_alpha(1 if sale == 1 else 1 - t / sale)
        if nueva:
            sube = {"zona": 20, "fundido": 0}.get(c["tipo"], 34)
            cr.set_source_surface(nueva, 0, round((1 - salida(t)) * e(sube)))
            cr.paint_with_alpha(t if sale == 1 else tramo(t, 0.08, 0.6))

    @staticmethod
    def _relevo(cr, vieja, nueva, t):
        """Sale una y luego entra la otra: así nunca se leen dos textos encimados."""
        for foto, alfa in ((vieja, 1 - tramo(t, 0, 0.36)), (nueva, tramo(t, 0.28, 0.8))):
            if foto and alfa > 0:
                cr.set_source_surface(foto)
                cr.paint_with_alpha(alfa)

    def _ficha(self, cr, w, h, c):
        """Una pantalla releva a la otra, y el cartel viaja de la tarjeta a su lugar."""
        t = c["t"]
        self._fondo(cr, w)
        self._relevo(cr, c["vieja"], c["nueva"], t)
        if c["llega"] is not None:
            k = vaiven(t)
            x, y, ancho, alto = (a + (b - a) * k for a, b in zip(c["desde"], c["hasta"]))
            fin_w, fin_h = c["hasta"][2:]
            cr.save()
            cr.translate(x, y)
            cr.scale(ancho / fin_w, alto / fin_h)
            c["llega"].pintar(cr, fin_w, fin_h)
            cr.restore()

    def _telon(self, cr, w, h, c):
        """La noche se recoge hasta la cabecera y deja ver el inicio (o el acceso)."""
        t, nueva = c["t"], c["nueva"]
        acceso = isinstance(self.fondo, FondoCompleto)
        cr.set_source_rgb(*FONDO)
        cr.paint()
        barra = self.ventana.alto_barra()
        orilla = self.ventana.pintar_telon(cr, w, barra, t, marca=False) - barra
        if nueva and acceso:
            cr.set_source_surface(nueva, 0, round((1 - salida(tramo(t, 0.35, 1))) * e(60)))
            cr.paint_with_alpha(tramo(t, 0.4, 0.85))
        elif nueva:
            # Lo de abajo asoma por la orilla suave de la noche; el título llega al final.
            alfa = tramo(t, 0.3, 0.75)
            velo = cairo.LinearGradient(0, orilla, 0, orilla + max(1, e(150) * (1 - tramo(t, 0.5, 0.9))))
            velo.add_color_stop_rgba(0, 0, 0, 0, 0)
            velo.add_color_stop_rgba(1, 0, 0, 0, alfa)
            cr.set_source_surface(nueva, 0, round((1 - salida(tramo(t, 0.3, 1))) * e(60)))
            cr.mask(velo)
            cr.save()
            cr.rectangle(0, 0, w, orilla)
            cr.clip()
            cr.set_source_surface(nueva)
            cr.paint_with_alpha(tramo(t, 0.7, 1))
            cr.restore()
        if c["vieja"] and t < 0.18:
            cr.set_source_surface(c["vieja"])
            cr.paint_with_alpha(1 - t / 0.18)
        self.ventana.pintar_telon(cr, w, barra, t, escena_=False)


# ------------------------------------------------------------------ ventana
class ArmazonMixin:
    # ------------------------------------------------------------ medidas
    def alto_barra(self):
        for barra in (self.headerbar, self._header_fs):
            if barra.get_mapped() and barra.get_allocated_height() > 1:
                return barra.get_allocated_height()
        return 0

    def alto_banda(self):
        return e(ALTO_BANDA_COMPACTA if self._compacto else ALTO_BANDA)

    def repintar_barra(self):
        self.headerbar.queue_draw()
        self._header_fs.queue_draw()

    # ------------------------------------------------------------ construcción
    def _construir_header(self):
        barra = Gtk.HeaderBar()
        barra.set_show_close_button(True)
        barra.set_title("")
        # GtkWindow copia su título al HeaderBar (p. ej. el de la película al
        # reproducir): un título propio vacío evita que tape las pestañas.
        barra.set_custom_title(Gtk.Box())
        clases(barra, "app-header")
        barra.connect("draw", self._pintar_barra)

        self._marca = Marca()
        self._fijas = [(self._marca, "margin-end", 20)]     # ver _medir_fijas
        barra.pack_start(self._marca)

        self._nav_box = Pestanas()
        self._fijas.append((self._nav_box, "spacing", 6))
        self._nav_box.set_valign(Gtk.Align.CENTER)
        for titulo, dibujo, tab in (("Inicio", "casa", "Inicio"), ("TV en vivo", "tv", "TV en vivo"),
                                    ("Películas y series", "cine", "cine")):
            b = clases(Gtk.Button(), "nav")
            dentro = caja()
            self._fijas += [(meter(dentro, icono(dibujo, 22)), "margin-start", 13),
                            (dentro, "spacing", 20)]
            entera(etiqueta(dentro, titulo))
            b.add(dentro)
            b.connect("clicked", lambda _w, t=tab: self.go(self._cine_tab if t == "cine" else t))
            self._nav_box.agregar(titulo, b)
        self._nav_box.set_no_show_all(True)
        barra.pack_start(self._nav_box)

        self._btn_cuenta = boton_icono(None, "cuenta", lambda: self.go("Mi cuenta"),
                                       "Tu cuenta", "redondo", 21)
        self._btn_cuenta.set_no_show_all(True)
        self._btn_cuenta.get_child().show()
        self._btn_pantalla_menu = boton_icono(None, "completa", self._alternar_pantalla_menu,
                                              "Pantalla completa (F11)", "redondo", 19)
        self.search = Gtk.SearchEntry()
        self.search.set_placeholder_text("Canal, película o serie")
        # Cede espacio antes que el menú: a 1024 px las pestañas se leen enteras.
        self.search.set_width_chars(8)
        self.search.set_max_width_chars(23)
        self.search.set_valign(Gtk.Align.CENTER)
        self.search.set_tooltip_text("Buscar en todo (Ctrl K)")
        clases(self.search, "search")
        # Sin sesión no hay nada que buscar ni pestañas que abrir: show_all() no
        # debe volver a mostrarlas; _actualizar_chrome decide.
        self.search.set_no_show_all(True)
        self.search.connect("changed", self._buscar_tecleado)
        self.search.connect("activate", lambda w: self._lanzar_busqueda(w.get_text().strip()))
        self.search.connect("stop-search", lambda _w: self._limpiar_busqueda())
        # Piezas que se mueven a la barra interna en pantalla completa.
        self._header_inicio = [self._marca, self._nav_box]
        self._header_fin = [self._btn_cuenta, self._btn_pantalla_menu, self.search]
        for pieza in self._header_fin:
            barra.pack_end(pieza)
        self._medir_fijas()
        return barra

    def _medir_fijas(self):
        """La barra no se vuelve a armar: sus medidas se ponen al día cuando cambia la escala."""
        for widget, propiedad, px in self._fijas:
            widget.set_property(propiedad, e(px))

    def _construir_shell(self):
        raiz = caja(True, 0, "app-root")
        # GTK oculta la barra de título en pantalla completa: esta barra
        # interna recibe sus piezas mientras el menú está a pantalla completa.
        self._header_fs = clases(Gtk.HeaderBar(), "app-header")
        self._header_fs.set_no_show_all(True)
        self._header_fs.connect("draw", self._pintar_barra)
        meter(raiz, self._header_fs)
        meter(raiz, self._construir_aviso())
        self.noche = Noche()
        self._fondo_noche = FondoNoche(self)
        self._bienvenida = None
        self.overlay = Gtk.Overlay()
        self.escenario = Escenario(self)
        self.banda = caja(True, 6)
        self.banda.set_no_show_all(True)
        self.banda.set_vexpand(False)       # su contenido va abajo, pero ella no crece
        self.content = caja(True, 0)
        meter(self.escenario, self.banda)
        meter(self.escenario, self.content, True)
        self.overlay.add(self.escenario)
        meter(raiz, self.overlay, True)
        self.add(raiz)

        self._toast_revealer = Gtk.Revealer()
        self._toast_revealer.set_transition_type(Gtk.RevealerTransitionType.SLIDE_UP)
        self._toast_revealer.set_transition_duration(220)
        self._toast_revealer.set_halign(Gtk.Align.CENTER)
        self._toast_revealer.set_valign(Gtk.Align.END)
        self._toast_revealer.set_margin_bottom(e(28))
        self._toast_box = caja(False, 10, "toast")
        self._toast_box.set_margin_top(e(10))
        self._toast_box.set_margin_bottom(e(16))
        self._toast_box.set_margin_start(e(20))
        self._toast_box.set_margin_end(e(20))
        self._toast_revealer.add(self._toast_box)
        self.overlay.add_overlay(self._toast_revealer)
        self.overlay.set_overlay_pass_through(self._toast_revealer, True)

        self._quieta_hasta = 0
        self._reloj_noche = Reloj(self.noche, self._puede_mecer, self._mecer)
        self.connect("set-focus", self._foco_nuevo)

    # ------------------------------------------------------------ escena
    def _puede_mecer(self):
        """Las colas se quedan quietas con video, al deslizar o si la ventana no está al frente."""
        return (isinstance(self.escenario.fondo, (FondoNoche, FondoCompleto))
                and not self._en_reproductor and self.escenario.cambio is None
                and not (self._bienvenida and self._bienvenida["fase"] == "entrada")
                and time.monotonic() > self._quieta_hasta and self.is_active()
                and self.escenario.get_mapped())

    def _mecer(self):
        w = self.escenario.get_allocated_width()
        barra = self.alto_barra()
        alto, enc = self.escenario.fondo.medidas(w)
        for x, y, ancho, largo in self.noche.zonas(enc):
            self.escenario.queue_draw_area(x, y - barra, ancho, min(largo, alto - y))

    def quieta(self, segundos=0.25):
        self._quieta_hasta = time.monotonic() + segundos

    def _pintar_barra(self, barra, cr):
        w, h = barra.get_allocated_width(), barra.get_allocated_height()
        cr.save()
        estado = self.get_window().get_state() if self.get_window() else 0
        llena = estado & (Gdk.WindowState.MAXIMIZED | Gdk.WindowState.FULLSCREEN
                          | Gdk.WindowState.TILED)
        if barra is self.headerbar and not llena:
            redondo(cr, 0, 0, w, h + 20, 10)
            cr.clip()
        cr.rectangle(0, 0, w, h)
        cr.clip()
        cr.set_source_rgb(*FONDO)
        cr.paint()
        cambio = self.escenario.cambio
        nuevo = self.escenario.fondo
        if cambio and cambio["tipo"] == "telon":
            self.pintar_telon(cr, w, 0, cambio["t"])
        elif cambio and cambio["fondo"] is not nuevo:
            if cambio["fondo"]:
                cambio["fondo"].pintar(cr, w)
            cr.push_group()
            cr.set_source_rgb(*FONDO)
            cr.paint()
            if nuevo:
                nuevo.pintar(cr, w)
            cr.pop_group_to_source()
            cr.paint_with_alpha(salida(tramo(cambio["t"], 0, 0.8)))
        elif nuevo:
            nuevo.pintar(cr, w)
        self.pintar_bienvenida(cr, w)
        cr.restore()
        return False

    # ------------------------------------------------------------ bienvenida
    def _empezar_bienvenida(self):
        """La noche se acerca despacio y aparece la marca; mientras, ya se está conectando."""
        if not activas():
            self._bienvenida = {"fase": "espera"}
            self._marca.visible = False
            self.escenario.fondo = FondoCompleto(self)
            return
        self._bienvenida = {"fase": "entrada", "t": 0.0, "luego": []}
        self._marca.visible = False
        self.escenario.fondo = FondoCompleto(self)

        def paso(t):
            self._bienvenida["t"] = t
            self.escenario.queue_draw()
            self.repintar_barra()

        def listo():
            self._bienvenida["fase"] = "espera"
            for fn in self._bienvenida.pop("luego", []):
                fn()
        # El primer cuadro de una ventana recién abierta tarda: se empieza cuando ya se ve.
        self._bienvenida["empezar"] = lambda: animar(self.escenario, ENTRADA_MS, paso, listo)
        GLib.timeout_add(60, lambda: self._bienvenida["empezar"]() and False)

    def tras_bienvenida(self, fn):
        """Corre fn cuando termina la entrada (o de una vez, si ya terminó)."""
        b = self._bienvenida
        if b and b["fase"] == "entrada":
            b["luego"].append(fn)
        else:
            fn()

    def _mensaje_bienvenida(self, texto):
        if self._bienvenida and self._bienvenida["fase"] in ("entrada", "espera"):
            self._bienvenida["mensaje"] = texto
            self.escenario.queue_draw()

    def _marca_grande(self, w, alto, k_vuelo=0.0, sube=0.0):
        """Dónde va la marca: al centro de la bienvenida o, volando, a su lugar en la barra."""
        _, ancho_letra, alto_letra = escena.medir_marca(self._marca)
        k = MARCA_GRANDE * medidas.factor
        x, y = (w - ancho_letra * k) / 2, alto * 0.3 - alto_letra * k / 2 + e(28) * sube
        if k_vuelo:
            barra = self._marca.get_parent()
            punto = (self._marca.translate_coordinates(barra, 0, 0) if barra else None) or (e(20), 0)
            fin = (punto[0], punto[1] + (self._marca.get_allocated_height()
                                         - alto_letra * medidas.factor) / 2)
            x, y = x + (fin[0] - x) * k_vuelo, y + (fin[1] - y) * k_vuelo
            k += (medidas.factor - k) * k_vuelo
        return x, y, k

    def pintar_bienvenida(self, cr, w):
        """En coordenadas de la ventana: la llaman la barra y el escenario, cada quien su parte."""
        b = self._bienvenida
        if not b or b["fase"] in ("telon", "fin") or not isinstance(self.escenario.fondo, FondoCompleto):
            return
        alto, _ = self.escenario.fondo.medidas(w)
        t = b["t"] if b["fase"] == "entrada" else 1.0
        if b["fase"] == "entrada":
            enc = escena.completa(w, alto, 1.09 - 0.09 * salida(t))
            self.noche.pintar_libre(cr, w, alto, enc, tramo(t, 0, 0.6))
        x, y, k = self._marca_grande(w, alto, sube=1 - salida(tramo(t, 0.12, 0.9)))
        pintar_marca(cr, self._marca, x, y, k, tramo(t, 0.12, 0.7))
        if b.get("mensaje"):
            letra = self._marca.create_pango_layout(b["mensaje"])
            letra.set_font_description(Pango.FontDescription(f"Geist, Noto Sans {e(18)}px"))
            ancho, _ = letra.get_pixel_size()
            cr.set_source_rgba(*MUTED, tramo(t, 0.5, 1))
            cr.move_to((w - ancho) / 2, y + escena.medir_marca(self._marca)[2] * k + e(18))
            PangoCairo.show_layout(cr, letra)

    def pintar_telon(self, cr, w, y0, t, escena_=True, marca=True):
        """La escena completa se recoge hasta ser la cabecera, y la marca vuela a la barra.

        Devuelve hasta dónde llega la escena, en coordenadas de la ventana.
        """
        alto = 0
        lleno = self.alto_barra() + self.escenario.get_allocated_height()
        k = vaiven(tramo(t, 0, 0.9))
        cr.save()
        cr.translate(0, -y0)
        if escena_:
            if isinstance(self.escenario.fondo, FondoCompleto):
                alto, enc = self.escenario.fondo.medidas(w)
            else:
                alto_fin, fin = self._fondo_noche.medidas(w)
                alto = lleno + (alto_fin - lleno) * k
                enc = escena.completa(w, lleno).hacia(fin, k)
            self.noche.pintar_libre(cr, w, alto, enc)
        if marca:
            pintar_marca(cr, self._marca, *self._marca_grande(w, lleno, k))
        cr.restore()
        return alto

    def telon_empieza(self):
        self._marca.visible = False
        self._bienvenida = {"fase": "telon"}

    def telon_abierto(self):
        """Ya está la cabecera en su lugar: aparecen las secciones."""
        if self._bienvenida:
            self._bienvenida["fase"] = "fin"
        self._marca.visible = True
        self.repintar_barra()

    def _revelar_nav(self):
        piezas = [self._nav_box, self.search, self._btn_cuenta]

        def paso(t):
            for i, pieza in enumerate(piezas):
                pieza.set_opacity(tramo(t, 0.1 * i, 0.7 + 0.1 * i))

        paso(0.0)
        GLib.timeout_add(420 if activas() else 0, lambda: animar(self.headerbar, 420, paso) and False)

    # ------------------------------------------------------------ banda y páginas
    def _limpiar(self):
        """Quita la pantalla actual. `self._cambio` dice cómo entra la siguiente."""
        self._anotar_lugar()
        foco = self.get_focus()
        if self._con_teclado() and (self._en_reproductor or foco is None
                                    or foco.is_ancestor(self.escenario)):
            # Antes de pintarse (120) y ya con medidas (110): la foto del cambio sale con su foco.
            GLib.idle_add(self._recibir_foco, priority=115)
        tipo, self._cambio = self._cambio, "vista"
        heroe, self._heroe = self._heroe, None
        if self._en_reproductor:
            self._detener_reproductor(guardar=True)
            self._restaurar_ventana()
            tipo = "entrada"
        self.escenario.preparar(tipo, heroe)
        self.ticket += 1
        for hijo in self.content.get_children():
            hijo.destroy()
        self._scroll = None
        self._serie_zona = None
        self._detalle_actual = None
        self._cartel_ficha = None
        self._rejilla = self._riel = None
        self._zona_busqueda = self._cine = None
        self._vista = self.tab_actual
        self.escenario.fondo = self._fondo_noche
        self.repintar_barra()

    def poner_banda(self, titulo=None, sub="", pie=None):
        """El título sobre la escena. Sin título, la pantalla ocupa todo el alto."""
        for hijo in self.banda.get_children():
            hijo.destroy()
        self._banda_sub = None
        if titulo is None:
            self.banda.hide()
            return
        self.banda.set_size_request(-1, self.alto_banda())
        self.banda.set_margin_start(e(MARGEN))
        self.banda.set_margin_end(e(MARGEN))
        dentro = caja(True, 4 if self._compacto else 6)
        dentro.set_valign(Gtk.Align.END)
        dentro.set_vexpand(True)
        dentro.set_margin_bottom(e(14))
        self._banda_titulo = etiqueta(dentro, titulo, "titulo")
        if pie is not None:
            meter(dentro, pie)
        else:
            self._banda_sub = etiqueta(dentro, sub, "subtitulo")
        meter(self.banda, dentro, True)
        dentro.show_all()
        self.banda.show()

    def _pagina(self, titulo=None, sub="", pie=None, margen=MARGEN):
        """Pantalla que se desliza completa."""
        self._limpiar()
        self.poner_banda(titulo, sub, pie)
        scroll = Gtk.ScrolledWindow()
        scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)
        scroll.set_can_focus(False)
        pagina = caja(True, 26)
        pagina.set_margin_start(e(margen))
        pagina.set_margin_end(e(margen))
        pagina.set_margin_top(e(16))
        pagina.set_margin_bottom(e(44))
        scroll.add(pagina)
        sin_autodesplazar(scroll)
        scroll.suave = Desplazamiento(scroll)
        scroll.get_vadjustment().connect("value-changed", lambda _a: self.quieta())
        self.content.pack_start(scroll, True, True, 0)
        self._scroll = scroll
        return pagina

    def _pagina_sin_scroll(self, titulo=None, sub="", pie=None):
        self._limpiar()
        self.poner_banda(titulo, sub, pie)
        pagina = caja(True, 0)
        self.content.pack_start(pagina, True, True, 0)
        return pagina

    def cartel_que_llega(self, url):
        """El cartel de la pantalla nueva que corresponde al que viaja, si está a la vista."""
        ancho, alto = self.escenario.medida()

        def buscar(widget):
            if not widget.get_mapped():
                return None
            if isinstance(widget, Cartel):
                if widget.url == url and widget.pix is not None:
                    x, y, w, h = self.escenario.zona(widget)
                    if 0 <= x and x + w <= ancho and 0 <= y and y + h * 0.6 <= alto:
                        return widget
                return None
            if isinstance(widget, Gtk.Container):
                return next(filter(None, map(buscar, widget.get_children())), None)
            return None

        return buscar(self.content)

    # ------------------------------------------------------------ avisos cortos
    def _notificar(self, texto, tipo="info"):
        if self._toast_timer:
            GLib.source_remove(self._toast_timer)
        for hijo in self._toast_box.get_children():
            hijo.destroy()
        meter(self._toast_box, icono({"check": "listo", "success": "listo",
                                      "error": "aviso"}.get(tipo, "info"), 19))
        etiqueta(self._toast_box, texto)
        poner_clase(self._toast_box, "error", tipo == "error")
        self._toast_box.show_all()
        self._toast_revealer.set_reveal_child(True)
        self._toast_timer = GLib.timeout_add(5200 if tipo == "error" else 3200, self._ocultar_toast)

    def _ocultar_toast(self):
        self._toast_timer = None
        self._toast_revealer.set_reveal_child(False)
        return False

    # ------------------------------------------------------------ foco
    def _modo_teclado(self, si):
        """El foco solo se marca cuando se usa el teclado o el control; un clic lo oculta."""
        self.set_focus_visible(si)
        poner_clase(self, "teclado", si)

    def _con_teclado(self):
        return self.get_style_context().has_class("teclado")

    def _recibir_foco(self):
        """Con teclado, cada pantalla recibe el foco: donde se quedó o en lo principal."""
        if self.get_focus() is not None or self._en_reproductor or not self._con_teclado():
            return False
        if self._rejilla in RejillaVirtual.por_acomodar:
            GLib.timeout_add(30, self._recibir_foco)
        elif self._detalle_actual:
            self._f_acciones.get_children()[0].grab_focus()
        else:
            llave = self._focos.get(self._vista)
            tarjeta = self._buscar_llave(self.content, llave) if llave else None
            if tarjeta is not None:
                tarjeta.grab_focus()
            else:
                self._enfocar_contenido()
        return False

    def _buscar_llave(self, raiz, llave):
        if getattr(raiz, "llave", None) == llave:
            return raiz
        hijos = raiz.get_children() if isinstance(raiz, Gtk.Container) else ()
        return next(filter(None, (self._buscar_llave(h, llave) for h in hijos)), None)

    def _foco_nuevo(self, _ventana, widget):
        """Desliza lo necesario para que se vea lo que recibe el foco."""
        if widget is None or not self._con_teclado():
            return
        GLib.idle_add(self._mostrar_foco, widget)

    def _mostrar_foco(self, widget):
        if not widget.has_focus():
            return False
        padre = widget.get_parent()
        while padre is not None:
            suave = getattr(padre, "suave", None)
            if suave is not None:
                dentro = padre.get_child().get_child()
                punto = widget.translate_coordinates(dentro, 0, 0)
                if punto:
                    if suave.adj is padre.get_hadjustment():
                        suave.mostrar(punto[0] + dentro.get_margin_start(),
                                      widget.get_allocated_width(), e(MARGEN))
                    else:
                        suave.mostrar(punto[1] + dentro.get_margin_top(),
                                      widget.get_allocated_height(), e(64))
            padre = padre.get_parent()
        return False

    def _barra_actual(self):
        return self._header_fs if self._header_fs.get_visible() else self.headerbar

    def _enfocar_contenido(self):
        """Baja de la barra a lo primero de la pantalla (o a donde iba la lista)."""
        lista = self._rejilla
        if lista is not None and lista.get_mapped() and lista.datos:
            return lista.enfocar(lista.indice)
        for zona in (self.banda, self.content):
            if zona.get_visible() and zona.child_focus(Gtk.DirectionType.TAB_FORWARD):
                return True
        return False

    def _enfocar_barra(self):
        activo = self._nav_box.botones.get(self._nav_box.activo) or self._btn_cuenta
        if activo.get_mapped():
            activo.grab_focus()
            return True
        return False

    def _enfocar_aviso(self):
        """El aviso de versión nueva queda entre la barra y el contenido."""
        if self._aviso.get_visible() and self._aviso_boton.get_sensitive():
            self._aviso_boton.grab_focus()
            return True
        return False

    def _flechas(self, evento):
        """Todo se recorre con flechas, también entre la barra y el contenido."""
        nombre = Gdk.keyval_name(evento.keyval) or ""
        nombre = nombre.replace("KP_", "")
        foco = self.get_focus()
        lista = self._rejilla
        en_lista = (lista is not None and foco is not None and lista.get_mapped()
                    and foco.is_ancestor(lista))
        if en_lista and nombre in ("Left", "Right", "Up", "Down", "Page_Up", "Page_Down",
                                   "Home", "End"):
            if lista.tecla(nombre):
                return True
        sentido = {"Up": Gtk.DirectionType.UP, "Down": Gtk.DirectionType.DOWN,
                   "Left": Gtk.DirectionType.LEFT, "Right": Gtk.DirectionType.RIGHT}.get(nombre)
        if sentido is None:
            return False
        if isinstance(foco, Gtk.Entry) and nombre in ("Left", "Right"):
            return False
        barra = self._barra_actual()
        if foco is None:
            return self._enfocar_contenido()
        if foco is barra or foco.is_ancestor(barra):
            if nombre == "Down":
                return self._enfocar_aviso() or self._enfocar_contenido()
            return barra.child_focus(sentido) or True
        if foco.is_ancestor(self._aviso):
            if nombre in ("Up", "Down"):
                return self._enfocar_barra() if nombre == "Up" else self._enfocar_contenido()
            return self._aviso.child_focus(sentido) or True
        if not foco.is_ancestor(self.escenario):
            return False
        if en_lista:
            # Por esa orilla se acaba la lista: a la izquierda están las categorías.
            if nombre == "Left" and self._riel is not None:
                return self._riel.enfocar_activa()
            if nombre == "Up":
                if self.banda.get_visible() and self.banda.child_focus(Gtk.DirectionType.TAB_FORWARD):
                    return True
                return self._enfocar_aviso() or self._enfocar_barra()
            return True
        if self.escenario.child_focus(sentido):
            return True
        if nombre == "Up":
            return self._enfocar_aviso() or self._enfocar_barra()
        return True
