"""TV en vivo: «Mis canales» arriba y la guía numerada debajo.

La fila con foco se invierte (papel con letra de tinta) y la enmarcan cuatro
cruces de registro que se deslizan a la siguiente con ↑/↓. Todo se maneja con
flechas, Enter, F (favorito), RePág/AvPág y números de canal.
"""
import math
import re
import time
from datetime import datetime

from gi.repository import Gtk, Gdk, GLib

from util import clave, normalizar, limpiar_categoria
from componentes import (caja, meter, etiqueta, boton, icono, menu_opciones,
                         progreso, estado_vacio, estado_error, esqueleto_grid)
from carteles import Cartel
import sello

LOTE = 60                 # filas de guía que se crean de una vez
ALTO_FILA = 88
MAX_RECIENTES = 12
TAM_SELLO = 36
MAX_MIS_CANALES = 16
ESPERA_NUMERO_MS = 1500
OCULTAS = {"test no usar"}          # categorías del proveedor que no son para clientes
TEMPORALES = {"eventos"}            # eventos de un día: al final de la guía
CHIPS = (("México", "mexico"), ("Deportes", "deportes"), ("Noticias", "noticias"),
         ("Infantiles", "infantiles"))
MOVIMIENTO_MS = 120
MARGEN_MARCAS = 26        # las cruces sobresalen 21 px: que nunca se recorten


ESCALA = 1.0              # la fija envivo() con el factor de letra de la ventana


def _e(px):
    """Medida fija escalada como la letra (pantalla grande a 3 m)."""
    return int(round(px * ESCALA))


def hora(ts):
    return datetime.fromtimestamp(ts).strftime("%H:%M")


def _animaciones():
    ajustes = Gtk.Settings.get_default()
    return ajustes is None or bool(ajustes.props.gtk_enable_animations)


def _num(row):
    try:
        return int(row.get("num"))
    except (TypeError, ValueError):
        return 10 ** 9


# ---------------------------------------------------------------------------
# Marcas de registro
class MarcasRegistro(Gtk.Overlay):
    """Cuatro cruces de registro que enmarcan al hijo con foco y se deslizan."""

    BRAZO = 11
    SALIDA = 10

    def __init__(self, hijo):
        super().__init__()
        self._hijo = hijo
        self.add(hijo)
        self._capa = Gtk.DrawingArea()
        self._capa.set_can_focus(False)
        self.add_overlay(self._capa)
        self.set_overlay_pass_through(self._capa, True)
        self._capa.connect("draw", self._dibujar)
        self.connect("size-allocate", lambda *_: self._reubicar())
        self._rect = None
        self._desde = None
        self._hacia = None
        self._t0 = 0.0
        self._tick = None
        self._objetivo = None

    def _medir(self, widget):
        if widget is None or widget.get_parent() is None:
            return None
        coords = widget.translate_coordinates(self, 0, 0)
        if not coords or coords[0] is None:
            return None
        return (coords[0], coords[1], widget.get_allocated_width(),
                widget.get_allocated_height())

    def seguir(self, widget):
        if self._objetivo is not widget:
            if self._objetivo is not None and getattr(self, "_id_alloc", None):
                try:
                    self._objetivo.disconnect(self._id_alloc)
                except TypeError:
                    pass
            self._id_alloc = widget.connect("size-allocate", lambda *_: self._reubicar())
        self._objetivo = widget
        hacia = self._medir(widget)
        if hacia is None or hacia[2] <= 1:
            # Aún sin tamaño: se ubica en cuanto GTK lo acomode.
            GLib.idle_add(self._reubicar)
            return
        if self._rect is None or not _animaciones():
            self._rect = hacia
            self._capa.queue_draw()
            return
        self._desde = self._rect
        self._hacia = hacia
        self._t0 = time.monotonic()
        if self._tick is None:
            self._tick = self._capa.add_tick_callback(self._paso)

    def soltar(self, widget=None):
        if widget is not None and widget is not self._objetivo:
            return
        if self._objetivo is not None and getattr(self, "_id_alloc", None):
            try:
                self._objetivo.disconnect(self._id_alloc)
            except TypeError:
                pass
            self._id_alloc = None
        self._objetivo = None
        self._rect = None
        self._capa.queue_draw()

    def _reubicar(self):
        if self._objetivo is not None and self._tick is None:
            rect = self._medir(self._objetivo)
            if rect is not None:
                self._rect = rect
                self._capa.queue_draw()
        return False

    def _paso(self, _w, _reloj):
        t = min(1.0, (time.monotonic() - self._t0) * 1000 / MOVIMIENTO_MS)
        e = 1 - pow(2, -10 * t) if t < 1 else 1.0
        self._rect = tuple(a + (b - a) * e for a, b in zip(self._desde, self._hacia))
        self._capa.queue_draw()
        if t >= 1:
            self._tick = None
            return GLib.SOURCE_REMOVE
        return GLib.SOURCE_CONTINUE

    def _dibujar(self, _w, cr):
        if self._rect is None:
            return False
        x, y, w, h = self._rect
        s, b = self.SALIDA, self.BRAZO
        cr.set_source_rgb(*sello.LILA)
        cr.set_line_width(2)
        for cx, cy in ((x - s, y - s), (x + w + s, y - s),
                       (x - s, y + h + s), (x + w + s, y + h + s)):
            cr.move_to(cx - b, cy)
            cr.line_to(cx + b, cy)
            cr.move_to(cx, cy - b)
            cr.line_to(cx, cy + b)
            cr.stroke()
            cr.arc(cx, cy, b * 0.45, 0, 2 * math.pi)
            cr.stroke()
        return False


# ---------------------------------------------------------------------------
# Piezas
def _logo(row, ancho, alto):
    caja_logo = caja(False, 0, "logo-tile")
    caja_logo.set_size_request(ancho, alto)
    caja_logo.set_valign(Gtk.Align.CENTER)
    if row.get("stream_icon"):
        caja_logo.add(Cartel(row["stream_icon"], height=alto, radius=0, fit="contain",
                             max_px=160, width=ancho, placeholder=False))
    else:
        caja_logo.pack_start(icono("tv-symbolic", 20), True, True, 0)
    return caja_logo


def _logo_sellado(row, ancho, alto, favorito):
    """Logo con el sello de favorito estampado sobre su esquina superior derecha."""
    capa = Gtk.Overlay()
    marco = caja(False, 0)
    ancho, alto = _e(ancho), _e(alto)
    marco.set_size_request(ancho + _e(18), alto + _e(16))
    logo = _logo(row, ancho, alto)
    logo.set_halign(Gtk.Align.START)
    logo.set_valign(Gtk.Align.END)
    meter(marco, logo)
    capa.add(marco)
    estampa = sello.Sello(_e(TAM_SELLO), lleno=True)
    estampa.set_halign(Gtk.Align.END)
    estampa.set_valign(Gtk.Align.START)
    estampa.set_tooltip_text("En Mis canales")
    estampa.set_no_show_all(True)
    estampa.set_visible(favorito)
    capa.add_overlay(estampa)
    capa.set_valign(Gtk.Align.CENTER)
    return capa, estampa


def _angosta(etq):
    """Etiqueta que acepta el ancho que le den y recorta con «…»."""
    etq.set_max_width_chars(1)
    return etq


class _ConEpg:
    """Comportamiento común: muestra ahora/después con su barra y hora de fin."""

    def _armar_epg(self, padre, con_fin=True):
        self.actual = None
        self.programa = _angosta(etiqueta(padre, "", "canal-programa"))
        fila = caja(False, 12)
        self.barra = progreso(None, 0.0, 4)
        self.barra.get_style_context().add_class("canal-barra")
        self.barra.set_valign(Gtk.Align.CENTER)
        meter(fila, self.barra, True)
        self.fin = etiqueta(fila, "", "canal-hora", xalign=1) if con_fin else None
        meter(padre, fila)
        self._fila_barra = fila
        fila.set_no_show_all(True)

    def sin_guia(self, texto):
        self.programa.set_text(texto)
        self.programa.get_style_context().add_class("dim")
        self._fila_barra.hide()

    def mostrar_epg(self, actual, siguiente):
        self.actual = actual
        self.siguiente = siguiente
        if actual:
            self.programa.get_style_context().remove_class("dim")
            self.programa.set_text(actual.get("title") or "Programa sin título")
            self.actualizar_avance()
            self._fila_barra.set_no_show_all(False)
            self._fila_barra.show_all()
            self._fila_barra.set_no_show_all(True)
        else:
            self.sin_guia("Sin guía de programación")
        despues = getattr(self, "despues", None)
        if despues is not None:
            if siguiente:
                despues.set_text(f"Después · {hora(siguiente['start'])}  "
                                 f"{siguiente.get('title') or ''}".rstrip())
            else:
                despues.set_text("")

    def mostrar_error(self):
        self.sin_guia("No pudimos leer la guía de este canal")

    def actualizar_avance(self):
        if not self.actual:
            return True
        ahora = time.time()
        inicio, fin = self.actual["start"], self.actual["end"]
        self.barra.set_fraction(max(0.0, min(1.0, (ahora - inicio) / max(1, fin - inicio))))
        if self.fin is not None:
            self.fin.set_text(hora(fin))
        return ahora < fin


class FilaCanal(Gtk.Button, _ConEpg):
    """Una fila de la guía: número, logo, nombre, ahora con barra y después."""

    def __init__(self, row, indice, categoria, favorito, al_ver, al_foco):
        Gtk.Button.__init__(self)
        self.row = row
        self.indice = indice
        self.epg_pedido = False
        self.siguiente = None
        self.set_relief(Gtk.ReliefStyle.NONE)
        self.get_style_context().add_class("fila-canal")
        self.set_size_request(-1, _e(ALTO_FILA))
        self.connect("clicked", lambda _w: al_ver(self.row))
        self.connect("focus-in-event", lambda *_: al_foco(self, True))
        self.connect("focus-out-event", lambda *_: al_foco(self, False))

        fila = caja(False, 20)
        fila.set_margin_start(16)
        fila.set_margin_end(20)
        self.add(fila)
        numero = etiqueta(fila, str(row.get("num") or ""), "canal-num", xalign=1)
        numero.set_size_request(_e(64), -1)
        logo, self.sello = _logo_sellado(row, 76, 50, favorito)
        meter(fila, logo)

        nombres = caja(True, 4)
        nombres.set_size_request(_e(260), -1)
        nombres.set_hexpand(False)
        nombres.set_valign(Gtk.Align.CENTER)
        arriba = caja(False, 10)
        meter(arriba, _angosta(etiqueta(None, row.get("name") or "Canal", "canal-nombre",
                                        tooltip=row.get("name") or None)), True)
        meter(nombres, arriba)
        _angosta(etiqueta(nombres, categoria, "canal-cat"))
        meter(fila, nombres)

        ahora = caja(True, 8)
        ahora.set_valign(Gtk.Align.CENTER)
        self._armar_epg(ahora)
        meter(fila, ahora, True)

        self.columna_despues = caja(True, 0)
        self.columna_despues.set_size_request(_e(280), -1)
        self.columna_despues.set_hexpand(False)
        self.columna_despues.set_valign(Gtk.Align.CENTER)
        self.despues = _angosta(etiqueta(self.columna_despues, "", "canal-despues"))
        meter(fila, self.columna_despues)

        if not row.get("epg_channel_id"):
            self.sin_guia("Sin guía de programación")

    def poner_favorito(self, favorito, estampar=False):
        self.sello.set_visible(favorito)
        if favorito and estampar:
            self.sello.estampar()

    def tinta(self, con_foco):
        # El sello va relleno de tinta: se lee igual sobre papel que sobre tinta.
        self.sello.queue_draw()


class PlacaCanal(Gtk.Button, _ConEpg):
    """Placa de «Mis canales»: un favorito o un canal visto hace poco."""

    def __init__(self, row, favorito, al_ver, al_foco):
        Gtk.Button.__init__(self)
        self.row = row
        self.siguiente = None
        self.set_relief(Gtk.ReliefStyle.NONE)
        self.get_style_context().add_class("placa-canal")
        self.set_size_request(_e(340), -1)
        self.connect("clicked", lambda _w: al_ver(self.row))
        self.connect("focus-in-event", lambda *_: al_foco(self, True))
        self.connect("focus-out-event", lambda *_: al_foco(self, False))

        # Compacta a lo alto para que la guía conserve sus ~7 filas en la TV.
        placa = caja(False, 14, margen=_e(14))
        self.add(placa)
        logo, self.sello = _logo_sellado(row, 60, 40, favorito)
        logo.set_valign(Gtk.Align.START)
        meter(placa, logo)
        columna = caja(True, 4)
        columna.set_valign(Gtk.Align.CENTER)
        arriba = caja(False, 10)
        etiqueta(arriba, str(row.get("num") or ""), "canal-num")
        meter(arriba, _angosta(etiqueta(None, row.get("name") or "Canal", "canal-nombre",
                                        tooltip=row.get("name") or None)), True)
        meter(columna, arriba)
        self._armar_epg(columna)
        meter(placa, columna, True)
        if not row.get("epg_channel_id"):
            self.sin_guia("Sin guía de programación")

    def poner_favorito(self, favorito, estampar=False):
        self.sello.set_visible(favorito)
        if favorito and estampar:
            self.sello.estampar()

    def tinta(self, con_foco):
        # El sello va relleno de tinta: se lee igual sobre papel que sobre tinta.
        self.sello.queue_draw()


# ---------------------------------------------------------------------------
class EnVivoMixin:
    """Pantalla TV en vivo y lo que comparte con Inicio y el reproductor."""

    # -------------------------------------------------------------- datos
    def _indice_live(self):
        filas = self.rows.get("live", [])
        if getattr(self, "_live_indice_de", None) is not filas:
            self._live_indice_de = filas
            self._live_por_clave = {clave("live", r): r for r in filas}
            self._live_por_num = {}
            for r in filas:
                self._live_por_num.setdefault(_num(r), r)
        return self._live_por_clave

    def _cat_norm(self, row):
        nombre = self.groups.get("live", {}).get(str(row.get("category_id")), "")
        return _norm_cat(nombre)

    def _nombre_cat(self, row):
        nombre = self.groups.get("live", {}).get(str(row.get("category_id")))
        return limpiar_categoria(nombre) if nombre else "Canal en vivo"

    def _canales_visibles(self):
        """Todos los canales para clientes, por número; eventos temporales al final."""
        filas = [r for r in self.rows.get("live", []) if self._cat_norm(r) not in OCULTAS]
        filas.sort(key=lambda r: (self._cat_norm(r) in TEMPORALES, _num(r)))
        return filas

    def _canales_filtrados(self, cat):
        filas = self._canales_visibles()
        if cat in (None, "all"):
            return filas
        return [r for r in filas
                if str(cat) == str(r.get("category_id"))
                or str(cat) in [str(x) for x in (r.get("category_ids") or [])]]

    def _cat_por_nombre(self, nombre_norm):
        for cid, nombre in self.groups.get("live", {}).items():
            if _norm_cat(nombre) == nombre_norm:
                return str(cid)
        return None

    def _es_favorito_live(self, row):
        return clave("live", row) in self.state["favoritos"]

    def _mis_canales(self):
        por_clave = self._indice_live()
        favoritos = [k for k in reversed(self.state["favoritos"]) if k.startswith("live:")]
        claves = favoritos + [k for k in self.state.get("recientes", []) if k not in favoritos]
        filas = []
        for k in claves:
            row = por_clave.get(k)
            if row is not None and self._cat_norm(row) not in OCULTAS:
                filas.append(row)
        return filas[:MAX_MIS_CANALES]

    def _recordar_canal(self, row):
        k = clave("live", row)
        recientes = [x for x in self.state.get("recientes", []) if x != k]
        self.state["recientes"] = [k] + recientes[:MAX_RECIENTES - 1]
        self._envivo_foco = k
        self._guardar_estado()

    def _alternar_favorito_live(self, row):
        k = clave("live", row)
        if k in self.state["favoritos"]:
            self.state["favoritos"].remove(k)
            agregado = False
            self._notificar(f"{row.get('name') or 'Canal'} salió de Mis canales")
        else:
            self.state["favoritos"].append(k)
            agregado = True
            self._notificar(f"{row.get('name') or 'Canal'} guardado en Mis canales", "success")
        self._guardar_estado()
        return agregado

    # -------------------------------------------------------------- vista
    def envivo(self):
        global ESCALA
        ESCALA = getattr(self, "_factor_letra", 1.0)
        self.tab_actual = "TV en vivo"
        self._actualizar_nav("TV en vivo")
        if self.catalogo_error or not self.catalogo_cargado:
            pagina = self._pagina()
            if self.catalogo_error:
                estado_error(pagina, "No pudimos cargar los canales", self.catalogo_error,
                             reintentar=self._recargar_catalogo,
                             secundario=lambda: self.go("Mi cuenta"),
                             secundario_texto="Revisar cuenta")
            else:
                etiqueta(pagina, "TV en vivo", "title")
                etiqueta(pagina, "Cargando canales…", "muted")
                esqueleto_grid(pagina, 2, 4, 120)
                self._asegurar_catalogo()
            self.show_all()
            return

        raiz = self._pagina_sin_scroll()
        raiz.get_style_context().add_class("envivo")
        ticket = self.ticket
        cat = self.state.get("envivo_cat", "all")
        if cat != "all" and cat not in self.groups.get("live", {}):
            cat = "all"
        ctx = {"ticket": ticket, "cat": cat, "filas": [], "widgets": [],
               "placas": [], "numero": ""}
        self._envivo_ctx = ctx

        arriba = caja(True, 6)
        arriba.set_margin_start(40)
        arriba.set_margin_end(40)
        arriba.set_margin_top(14)
        meter(raiz, arriba)

        # Cabecera: título, conteo, número tecleado y reloj --------------
        cabecera = caja(False, 18)
        etiqueta(cabecera, "TV en vivo", "title")
        ctx["conteo"] = etiqueta(cabecera, "", "envivo-conteo")
        ctx["conteo"].set_valign(Gtk.Align.END)
        ctx["conteo"].set_margin_bottom(4)
        meter(cabecera, caja(False, 0), True)
        ctx["marcador"] = etiqueta(cabecera, "", "marcador-numero", xalign=1)
        ctx["marcador"].set_no_show_all(True)
        ctx["reloj"] = etiqueta(cabecera, time.strftime("%H:%M"), "envivo-reloj", xalign=1)
        meter(arriba, cabecera)

        # Mis canales ----------------------------------------------------
        etiqueta(arriba, "Mis canales", "section")
        ctx["zona_mis"] = caja(True, 0)
        meter(arriba, ctx["zona_mis"])
        self._armar_mis_canales(ctx)

        # Categorías -----------------------------------------------------
        ctx["zona_chips"] = caja(False, 8, "envivo-chips")
        meter(arriba, ctx["zona_chips"])
        self._armar_chips(ctx)

        # Guía -----------------------------------------------------------
        scroll = Gtk.ScrolledWindow()
        scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)
        scroll.get_style_context().add_class("guia-scroll")
        scroll.set_margin_top(8)
        lista = caja(True, 0, "guia")
        lista.set_margin_start(MARGEN_MARCAS)
        lista.set_margin_end(MARGEN_MARCAS)
        lista.set_margin_top(MARGEN_MARCAS)
        lista.set_margin_bottom(MARGEN_MARCAS + 10)
        marcas = MarcasRegistro(lista)
        scroll.add(marcas)
        meter(raiz, scroll, True)
        ctx.update({"scroll": scroll, "lista": lista, "marcas": marcas})
        vadj = scroll.get_vadjustment()
        vadj.connect("value-changed", lambda *_: self._envivo_al_desplazar(ctx))
        scroll.connect("size-allocate", lambda *_: self._envivo_columnas(ctx))

        self._llenar_guia(ctx)
        GLib.timeout_add_seconds(30, self._envivo_reloj, ctx)
        self.show_all()
        GLib.idle_add(self._envivo_foco_inicial, ctx)

    def _envivo_vigente(self, ctx):
        return (getattr(self, "_envivo_ctx", None) is ctx and self.ticket == ctx["ticket"]
                and not self._en_reproductor)

    # Mis canales ---------------------------------------------------------
    def _armar_mis_canales(self, ctx):
        zona = ctx["zona_mis"]
        for hijo in zona.get_children():
            hijo.destroy()
        ctx["placas"] = []
        canales = self._mis_canales()
        if not canales:
            vacio = caja(False, 20, "mis-vacio")
            meter(vacio, sello.Sello(64, texto=True))
            textos = caja(True, 4)
            textos.set_valign(Gtk.Align.CENTER)
            etiqueta(textos, "Pulsa F en cualquier canal para guardarlo aquí", "mis-vacio-titulo")
            etiqueta(textos, "Los canales que veas también aparecerán aquí.", "muted")
            meter(vacio, textos, True)
            meter(zona, vacio)
            zona.show_all()
            return
        scroll = Gtk.ScrolledWindow()
        scroll.set_policy(Gtk.PolicyType.AUTOMATIC, Gtk.PolicyType.NEVER)
        scroll.set_overlay_scrolling(True)
        tira = caja(False, 14, "mis-tira")
        tira.set_margin_start(MARGEN_MARCAS)
        tira.set_margin_end(MARGEN_MARCAS)
        tira.set_margin_top(MARGEN_MARCAS - 4)
        tira.set_margin_bottom(MARGEN_MARCAS - 4)
        marcas = MarcasRegistro(tira)
        scroll.add(marcas)
        ctx["tira_scroll"] = scroll
        ctx["tira_marcas"] = marcas
        for row in canales:
            placa = PlacaCanal(row, self._es_favorito_live(row), self._envivo_ver,
                               lambda w, foco: self._envivo_al_foco(ctx, w, foco))
            meter(tira, placa)
            ctx["placas"].append(placa)
            if row.get("epg_channel_id"):
                self._cargar_epg(placa)
        meter(zona, scroll)
        zona.show_all()

    # Chips ---------------------------------------------------------------
    def _armar_chips(self, ctx):
        zona = ctx["zona_chips"]
        for hijo in zona.get_children():
            hijo.destroy()
        ctx["chips"] = []

        def chip(texto, valor):
            activo = ctx["cat"] == valor
            b = boton(zona, texto, lambda: self._envivo_cat(ctx, valor),
                      "chip active" if activo else "chip", recortar=False)
            b.valor = valor
            ctx["chips"].append(b)
            return b

        chip("Todos", "all")
        fijos = set()
        for texto, norm in CHIPS:
            cid = self._cat_por_nombre(norm)
            if cid:
                fijos.add(cid)
                chip(texto, cid)
        restantes = []
        for cid, nombre in self.groups.get("live", {}).items():
            n = _norm_cat(nombre)
            if str(cid) in fijos or n in OCULTAS:
                continue
            restantes.append((n in TEMPORALES, limpiar_categoria(nombre), str(cid)))
        restantes.sort()
        if restantes:
            activo = next((nombre for _t, nombre, cid in restantes if cid == ctx["cat"]), None)
            mas = menu_opciones(zona, activo or "Más categorías",
                                [(nombre, cid) for _t, nombre, cid in restantes],
                                lambda valor: self._envivo_cat(ctx, valor),
                                clase="chip active" if activo else "chip",
                                icono_nombre="pan-down-symbolic", activo=ctx["cat"])
            mas.valor = activo and ctx["cat"]
            ctx["chips"].append(mas)
        zona.show_all()

    def _envivo_cat(self, ctx, valor):
        if not self._envivo_vigente(ctx):
            return
        ctx["cat"] = valor
        self.state["envivo_cat"] = valor
        self._guardar_estado()
        self._armar_chips(ctx)
        self._llenar_guia(ctx)
        ctx["lista"].show_all()
        self._envivo_enfocar_chip(ctx)

    def _envivo_enfocar_chip(self, ctx):
        for b in ctx.get("chips", []):
            if getattr(b, "valor", None) == ctx["cat"]:
                b.grab_focus()
                return True
        if ctx.get("chips"):
            ctx["chips"][0].grab_focus()
            return True
        return False

    # Guía ----------------------------------------------------------------
    def _llenar_guia(self, ctx):
        lista = ctx["lista"]
        ctx["marcas"].soltar()
        for hijo in lista.get_children():
            hijo.destroy()
        ctx["widgets"] = []
        ctx["filas"] = self._canales_filtrados(ctx["cat"])
        self._zap_lista = ctx["filas"]
        total = len(ctx["filas"])
        ctx["conteo"].set_text(f"{total:,} canales" if total != 1 else "1 canal")
        ctx["scroll"].get_vadjustment().set_value(0)
        if not total:
            estado_vacio(lista, "tv-symbolic", "No hay canales en esta categoría",
                         "Prueba con otra categoría o vuelve a todos los canales.",
                         "Ver todos los canales", lambda: self._envivo_cat(ctx, "all"))
            return
        self._envivo_crear_hasta(ctx, LOTE)
        GLib.idle_add(self._envivo_pedir_epg, ctx)

    def _envivo_crear_hasta(self, ctx, n):
        n = min(n, len(ctx["filas"]))
        favoritos = set(self.state["favoritos"])
        al_foco = lambda w, foco: self._envivo_al_foco(ctx, w, foco)  # noqa: E731
        nuevos = []
        while len(ctx["widgets"]) < n:
            i = len(ctx["widgets"])
            row = ctx["filas"][i]
            fila = FilaCanal(row, i, self._nombre_cat(row), clave("live", row) in favoritos,
                             self._envivo_ver, al_foco)
            meter(ctx["lista"], fila)
            ctx["widgets"].append(fila)
            nuevos.append(fila)
        for fila in nuevos:
            fila.show_all()
            fila.columna_despues.set_no_show_all(True)
            fila.columna_despues.set_visible(ctx.get("con_despues", True))

    def _envivo_columnas(self, ctx):
        """En ventanas angostas la columna «Después» cede su espacio a «Ahora»."""
        ancho = ctx["scroll"].get_allocated_width()
        con_despues = ancho >= _e(1180)
        if ctx.get("con_despues") == con_despues:
            return
        ctx["con_despues"] = con_despues
        for fila in ctx["widgets"]:
            fila.columna_despues.set_visible(con_despues)

    def _envivo_al_desplazar(self, ctx):
        if not self._envivo_vigente(ctx):
            return
        adj = ctx["scroll"].get_vadjustment()
        if adj.get_value() + adj.get_page_size() > adj.get_upper() - 4 * _e(ALTO_FILA):
            self._envivo_crear_hasta(ctx, len(ctx["widgets"]) + LOTE)
        if ctx.get("epg_timer"):
            GLib.source_remove(ctx["epg_timer"])
        ctx["epg_timer"] = GLib.timeout_add(140, self._envivo_pedir_epg, ctx)

    def _envivo_pedir_epg(self, ctx):
        """Pide la guía solo de las filas que se ven (y una de margen)."""
        ctx["epg_timer"] = None
        if not self._envivo_vigente(ctx):
            return False
        adj = ctx["scroll"].get_vadjustment()
        arriba = adj.get_value() - _e(ALTO_FILA)
        abajo = adj.get_value() + adj.get_page_size() + _e(ALTO_FILA)
        for fila in ctx["widgets"]:
            if fila.epg_pedido or not fila.row.get("epg_channel_id"):
                continue
            y = fila.translate_coordinates(ctx["lista"], 0, 0)
            if not y or y[1] is None:
                continue
            if arriba <= y[1] <= abajo:
                fila.epg_pedido = True
                self._cargar_epg(fila)
        return False

    def _envivo_reloj(self, ctx):
        if getattr(self, "_envivo_ctx", None) is not ctx or self.ticket != ctx["ticket"]:
            return False
        ctx["reloj"].set_text(time.strftime("%H:%M"))
        for w in ctx["widgets"] + ctx["placas"]:
            if w.actual and not w.actualizar_avance():
                # Terminó el programa: se vuelve a pedir la guía de ese canal.
                self.epg_cache.pop(w.row.get("stream_id"), None)
                if isinstance(w, FilaCanal):
                    w.epg_pedido = False
                else:
                    self._cargar_epg(w)
        self._envivo_pedir_epg(ctx)
        return True

    # Foco y teclado -------------------------------------------------------
    def _envivo_al_foco(self, ctx, widget, foco):
        marcas = ctx["marcas"] if isinstance(widget, FilaCanal) else ctx.get("tira_marcas")
        widget.tinta(foco)
        if marcas is None:
            return False
        if foco:
            marcas.seguir(widget)
            self._envivo_a_la_vista(ctx, widget)
            if isinstance(widget, FilaCanal):
                ctx["indice"] = widget.indice
        else:
            GLib.idle_add(self._envivo_soltar_si_salio, marcas, widget)
        return False

    @staticmethod
    def _envivo_soltar_si_salio(marcas, widget):
        if not widget.has_focus():
            marcas.soltar(widget)
        return False

    def _envivo_a_la_vista(self, ctx, widget):
        if isinstance(widget, FilaCanal):
            scroll, contenedor, vertical = ctx["scroll"], ctx["lista"], True
        else:
            scroll, contenedor, vertical = ctx.get("tira_scroll"), widget.get_parent(), False
        if scroll is None:
            return
        coords = widget.translate_coordinates(contenedor, 0, 0)
        if not coords or coords[0] is None:
            return
        if vertical:
            adj = scroll.get_vadjustment()
            y = coords[1] + contenedor.get_margin_top()
            # Siempre se ve un canal más arriba y abajo del que tiene el foco.
            holgura = _e(ALTO_FILA) + MARGEN_MARCAS
            adj.clamp_page(y - holgura, y + widget.get_allocated_height() + holgura)
        else:
            adj = scroll.get_hadjustment()
            x = coords[0] + contenedor.get_margin_start()
            adj.clamp_page(x - MARGEN_MARCAS - 40,
                           x + widget.get_allocated_width() + MARGEN_MARCAS + 40)

    def _envivo_foco_inicial(self, ctx):
        if not self._envivo_vigente(ctx):
            return False
        foco = getattr(self, "_envivo_foco", None)
        if foco:
            indice = next((i for i, r in enumerate(ctx["filas"])
                           if clave("live", r) == foco), None)
            if indice is not None:
                self._envivo_enfocar_fila(ctx, indice)
                return False
        if ctx["placas"]:
            ctx["placas"][0].grab_focus()
        elif ctx["widgets"]:
            ctx["widgets"][0].grab_focus()
        return False

    def _envivo_enfocar_fila(self, ctx, indice):
        if not ctx["filas"]:
            return
        indice = max(0, min(len(ctx["filas"]) - 1, indice))
        if indice >= len(ctx["widgets"]):
            self._envivo_crear_hasta(ctx, indice + LOTE)
        fila = ctx["widgets"][indice]
        if fila.get_allocated_height() <= 1:
            # Recién creada: GTK la acomoda en el siguiente ciclo.
            GLib.idle_add(lambda: (fila.grab_focus(), False)[1])
        else:
            fila.grab_focus()

    def _tecla_envivo(self, evento):
        ctx = getattr(self, "_envivo_ctx", None)
        if ctx is None or not self._envivo_vigente(ctx):
            return False
        foco = self.get_focus()
        if isinstance(foco, Gtk.Entry):
            return False
        k = evento.keyval
        digito = _digito(k)
        if digito is not None:
            self._envivo_numero(ctx, ctx["numero"] + digito)
            return True
        if ctx["numero"]:
            if k in (Gdk.KEY_Return, Gdk.KEY_KP_Enter):
                self._envivo_ir_a_numero(ctx, reproducir=True)
                return True
            if k == Gdk.KEY_BackSpace:
                self._envivo_numero(ctx, ctx["numero"][:-1])
                return True
            if k == Gdk.KEY_Escape:
                self._envivo_numero(ctx, "")
                return True
        en_fila = isinstance(foco, FilaCanal)
        en_placa = isinstance(foco, PlacaCanal)
        en_chip = foco in ctx.get("chips", [])
        if k in (Gdk.KEY_f, Gdk.KEY_F) and (en_fila or en_placa):
            self._envivo_favorito(ctx, foco)
            return True
        if en_fila and k in (Gdk.KEY_Up, Gdk.KEY_Down, Gdk.KEY_Page_Up, Gdk.KEY_Page_Down,
                             Gdk.KEY_Home, Gdk.KEY_End):
            paso = max(1, int(ctx["scroll"].get_allocated_height() / _e(ALTO_FILA)) - 1)
            destino = {Gdk.KEY_Up: foco.indice - 1, Gdk.KEY_Down: foco.indice + 1,
                       Gdk.KEY_Page_Up: foco.indice - paso,
                       Gdk.KEY_Page_Down: foco.indice + paso,
                       Gdk.KEY_Home: 0, Gdk.KEY_End: len(ctx["filas"]) - 1}[k]
            if destino < 0 and k == Gdk.KEY_Up:
                return self._envivo_enfocar_chip(ctx)
            self._envivo_enfocar_fila(ctx, destino)
            return True
        if en_chip and k == Gdk.KEY_Down and ctx["filas"]:
            self._envivo_enfocar_fila(ctx, ctx.get("indice", 0))
            return True
        if en_chip and k == Gdk.KEY_Up and ctx["placas"]:
            ctx["placas"][0].grab_focus()
            return True
        if en_placa and k == Gdk.KEY_Down:
            return self._envivo_enfocar_chip(ctx)
        if (en_fila or en_placa) and k == Gdk.KEY_BackSpace:
            return self._envivo_canal_anterior()
        return False

    def _envivo_canal_anterior(self):
        recientes = self.state.get("recientes", [])
        if not recientes:
            return False
        row = self._indice_live().get(recientes[0])
        if row is None:
            return False
        self._envivo_ver(row)
        return True

    def _envivo_favorito(self, ctx, widget):
        agregado = self._alternar_favorito_live(widget.row)
        k = clave("live", widget.row)
        for w in ctx["widgets"]:
            if clave("live", w.row) == k:
                w.poner_favorito(agregado, estampar=True)
        en_tira = isinstance(widget, PlacaCanal)
        self._armar_mis_canales(ctx)
        if en_tira:
            # El foco se queda en la tira: misma placa si sigue, o la primera.
            destino = next((p for p in ctx["placas"] if clave("live", p.row) == k),
                           ctx["placas"][0] if ctx["placas"] else None)
            if destino is not None:
                destino.grab_focus()
            else:
                self._envivo_enfocar_chip(ctx)
        else:
            for p in ctx["placas"]:
                if clave("live", p.row) == k:
                    p.poner_favorito(agregado, estampar=True)

    def _envivo_numero(self, ctx, texto):
        ctx["numero"] = texto[:4]
        if ctx.get("numero_timer"):
            GLib.source_remove(ctx["numero_timer"])
            ctx["numero_timer"] = None
        marcador = ctx["marcador"]
        if not ctx["numero"]:
            marcador.hide()
            return
        marcador.set_text(f"Canal {ctx['numero']}")
        marcador.show()
        ctx["numero_timer"] = GLib.timeout_add(
            ESPERA_NUMERO_MS, lambda: self._envivo_ir_a_numero(ctx, reproducir=False))

    def _envivo_ir_a_numero(self, ctx, reproducir):
        numero = ctx["numero"]
        ctx["numero_timer"] = None
        self._envivo_numero(ctx, "")
        if not self._envivo_vigente(ctx) or not numero:
            return False
        self._indice_live()
        row = self._live_por_num.get(int(numero))
        if row is None or self._cat_norm(row) in OCULTAS:
            self._notificar(f"No hay canal {numero} en tu lista", "error")
            return False
        if reproducir:
            self._envivo_ver(row)
            return False
        k = clave("live", row)
        indice = next((i for i, r in enumerate(ctx["filas"]) if clave("live", r) == k), None)
        if indice is None:
            self._envivo_cat(ctx, "all")
            indice = next((i for i, r in enumerate(ctx["filas"])
                           if clave("live", r) == k), 0)
        self._envivo_enfocar_fila(ctx, indice)
        return False

    # Reproducir ----------------------------------------------------------
    def _envivo_ver(self, row):
        ctx = getattr(self, "_envivo_ctx", None)
        if ctx is not None and self._envivo_vigente(ctx) and ctx["filas"]:
            self._zap_lista = ctx["filas"]
        elif not getattr(self, "_zap_lista", None):
            self._zap_lista = self._canales_visibles()
        self._reproducir("live", row, volver=lambda: self.go("TV en vivo"))

    # Inicio -------------------------------------------------------------
    def _mis_canales_inicio(self, pagina):
        """Fila «Mis canales» de Inicio; con la lista vacía enseña cómo llenarla."""
        global ESCALA
        ESCALA = getattr(self, "_factor_letra", 1.0)
        canales = self._mis_canales()
        self._seccion_accion(pagina, "Mis canales", "Ver la guía  →",
                             lambda: self.go("TV en vivo"))
        if not canales:
            vacio = caja(False, 20, "mis-vacio")
            meter(vacio, sello.Sello(64, texto=True))
            textos = caja(True, 4)
            textos.set_valign(Gtk.Align.CENTER)
            etiqueta(textos, "Pulsa F en cualquier canal para guardarlo aquí",
                     "mis-vacio-titulo")
            etiqueta(textos, "En TV en vivo encuentras la guía completa por número.", "muted")
            meter(vacio, textos, True)
            b = boton(vacio, "Abrir TV en vivo", lambda: self.go("TV en vivo"), "secondary")
            b.set_valign(Gtk.Align.CENTER)
            meter(pagina, vacio)
            return
        scroll = Gtk.ScrolledWindow()
        scroll.set_policy(Gtk.PolicyType.AUTOMATIC, Gtk.PolicyType.NEVER)
        scroll.set_overlay_scrolling(True)
        tira = caja(False, 14, "mis-tira")
        tira.set_margin_start(MARGEN_MARCAS)
        tira.set_margin_end(MARGEN_MARCAS)
        tira.set_margin_top(MARGEN_MARCAS - 4)
        tira.set_margin_bottom(MARGEN_MARCAS - 4)
        marcas = MarcasRegistro(tira)
        scroll.add(marcas)
        ctx = {"marcas": None, "tira_marcas": marcas, "tira_scroll": scroll}
        for row in canales:
            placa = PlacaCanal(row, self._es_favorito_live(row), self._envivo_ver,
                               lambda w, foco: self._envivo_al_foco(ctx, w, foco))
            meter(tira, placa)
            if row.get("epg_channel_id"):
                self._cargar_epg(placa)
        meter(pagina, scroll)


def _norm_cat(nombre):
    """«TEST (NO USAR)» → «test no usar»: sin acentos, signos ni espacios dobles."""
    return " ".join(re.sub(r"[^a-z0-9ñ]+", " ", normalizar(nombre)).split())


def _digito(keyval):
    if Gdk.KEY_0 <= keyval <= Gdk.KEY_9:
        return str(keyval - Gdk.KEY_0)
    if Gdk.KEY_KP_0 <= keyval <= Gdk.KEY_KP_9:
        return str(keyval - Gdk.KEY_KP_0)
    return None
