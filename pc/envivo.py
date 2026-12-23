"""TV en vivo: las categorías a la izquierda y la guía numerada a la derecha.

Todo se maneja con flechas, Enter, F (guardar en Mis canales), RePág/AvPág y números de canal.
"""
import re
import time
from datetime import datetime

from gi.repository import Gdk, GLib, Gtk

from armazon import MARGEN
from carteles import Cartel
from componentes import (Esqueleto, Tira, angosta, boton_icono, caja, clases, entera,
                         estado_error, estado_vacio, etiqueta, formas_canales, meter,
                         play_redondo, poner_clase, progreso)
from medidas import e
from util import clave, limpiar_categoria, normalizar
from zapping import digito
from virtual import RejillaVirtual
from vistas import Riel, cuantos

ALTO_FILA = 84
MAX_RECIENTES = 12
MAX_MIS_CANALES = 16
ESPERA_NUMERO_MS = 1500
ESPERA_GUIA_MS = 160                # la guía se pide cuando la lista se detiene
OCULTAS = {"test no usar"}          # categorías del proveedor que no son para clientes
TEMPORALES = {"eventos"}            # eventos de un día: al final de la guía
PRIMERO = ("mexico", "deportes", "noticias", "infantiles")


def hora(ts):
    return datetime.fromtimestamp(ts).strftime("%H:%M")


def _num(row):
    try:
        return int(row.get("num"))
    except (TypeError, ValueError):
        return 10 ** 9


# ------------------------------------------------------------------ piezas
class _ConEpg:
    """Lo que pasa ahora, con su barra y la hora en que termina."""

    def _armar_epg(self, padre):
        self.actual = self.siguiente = None
        self.programa = angosta(etiqueta(padre, "", "canal-programa"))
        self._avance = caja(False, 12)
        self.barra = progreso(None)
        meter(self._avance, self.barra, True)
        self.fin = entera(etiqueta(self._avance, "", "canal-hora", xalign=1))
        self._avance.show_all()
        self._avance.set_no_show_all(True)
        self._avance.hide()
        meter(padre, self._avance)
        self.despues = None

    def sin_guia(self, texto="Sin guía de programación"):
        self.actual = None
        self.programa.set_text(texto)
        poner_clase(self.programa, "dim", True)
        self._avance.hide()
        self.poner_despues(None)

    def esperar_guia(self):
        self.sin_guia("" if self.row.get("epg_channel_id") else "Sin guía de programación")

    def mostrar_epg(self, actual, siguiente):
        if not actual:
            self.sin_guia()
        else:
            self.actual = actual
            self.programa.set_text(actual.get("title") or "Programa sin título")
            poner_clase(self.programa, "dim", False)
            self.actualizar_avance()
            self._avance.show()
        self.poner_despues(siguiente)

    def poner_despues(self, programa):
        if self.despues is not None:
            self.rotulo.set_text(f"Después, {hora(programa['start'])}" if programa else "")
            self.despues.set_text(str(programa.get("title") or "") if programa else "")

    def mostrar_error(self):
        self.sin_guia("No pudimos leer la guía de este canal")

    def actualizar_avance(self):
        """Mueve la barra. Devuelve False si el programa ya terminó."""
        if not self.actual:
            return True
        ahora = time.time()
        inicio, fin = self.actual["start"], self.actual["end"]
        self.barra.set_fraction(max(0.0, min(1.0, (ahora - inicio) / max(1, fin - inicio))))
        self.fin.set_text(hora(fin))
        return ahora < fin


class FilaCanal(Gtk.Overlay, _ConEpg):
    """Una fila de la guía: número, logo, nombre, ahora con su barra y después."""

    ANCHA = 960     # desde aquí cabe también lo que sigue después

    def __init__(self, al_ver, al_guardar):
        Gtk.Overlay.__init__(self)
        self.row = {}
        self.foco = clases(Gtk.Button(), "fila-canal")
        self.foco.connect("clicked", lambda _w: al_ver(self.row))
        fila = caja(False, 18)
        self.numero = etiqueta(fila, "", "canal-num", xalign=1)
        self.numero.set_size_request(e(50), -1)
        self.logo = Cartel(None, width=78, height=52, radius=10, tipo="canal", max_px=200)
        self.logo.set_valign(Gtk.Align.CENTER)
        meter(fila, self.logo)
        nombres = caja(True, 3)
        nombres.set_size_request(e(204), -1)
        nombres.set_valign(Gtk.Align.CENTER)
        self.nombre = angosta(etiqueta(nombres, "", "canal-nombre"))
        self.categoria = angosta(etiqueta(nombres, "", "canal-cat"))
        meter(fila, nombres)
        ahora = caja(True, 8)
        ahora.set_valign(Gtk.Align.CENTER)
        self._armar_epg(ahora)
        meter(fila, ahora, True)
        self.columna = caja(True, 3)
        self.columna.set_size_request(e(222), -1)
        self.columna.set_valign(Gtk.Align.CENTER)
        self.columna.set_margin_start(e(16))
        self.rotulo = etiqueta(self.columna, "", "canal-cat")
        self.despues = angosta(etiqueta(self.columna, "", "canal-despues"))
        self.columna.show_all()
        self.columna.set_no_show_all(True)
        self.columna.hide()
        meter(fila, self.columna)
        hueco = caja()              # aquí va encima el botón de guardar
        hueco.set_size_request(e(38), -1)
        meter(fila, hueco)
        meter(fila, play_redondo())
        self.foco.add(fila)
        self.add(self.foco)
        self.guardar = boton_icono(None, "estrella", lambda: al_guardar(self), "", tam=20)
        self.guardar.set_can_focus(False)
        self.guardar.set_halign(Gtk.Align.END)
        self.guardar.set_margin_end(e(14 + 36 + 17))
        self.add_overlay(self.guardar)
        self.show_all()

    def al_medir(self, ancho):
        self.columna.set_visible(ancho >= e(self.ANCHA))

    def poner(self, row, categoria, favorito):
        self.row = row
        nombre = str(row.get("name") or "Canal")
        self.numero.set_text(str(row.get("num") or ""))
        self.nombre.set_text(nombre)
        self.foco.set_tooltip_text(nombre)
        self.categoria.set_text(categoria)
        self.logo.cambiar(row.get("stream_icon"), nombre)
        self.poner_favorito(favorito)
        self.esperar_guia()

    def poner_favorito(self, favorito):
        poner_clase(self.guardar, "guardado", favorito)
        texto = "Quitar de Mis canales (F)" if favorito else "Guardar en Mis canales (F)"
        self.guardar.set_tooltip_text(texto)
        self.guardar.get_accessible().set_name(texto)


class PlacaCanal(Gtk.Button, _ConEpg):
    """Un canal guardado o visto hace poco."""

    ANCHO = 320

    def __init__(self, row, al_ver):
        Gtk.Button.__init__(self)
        self.row, self.llave = row, clave("live", row)
        clases(self, "tarjeta placa-canal")
        self.set_size_request(e(self.ANCHO), -1)
        self.connect("clicked", lambda _w: al_ver(self.row))
        placa = caja(False, 14, margen=14)
        nombre = str(row.get("name") or "Canal")
        logo = Cartel(row.get("stream_icon"), width=74, height=52, radius=10, tipo="canal",
                      max_px=200)
        logo.cambiar(row.get("stream_icon"), nombre)
        logo.set_valign(Gtk.Align.CENTER)
        meter(placa, logo)
        columna = caja(True, 5)
        columna.set_valign(Gtk.Align.CENTER)
        arriba = caja(False, 9)
        meter(arriba, angosta(etiqueta(None, nombre, "nombre")), True)
        entera(etiqueta(arriba, str(row.get("num") or ""), "canal-hora"))
        meter(columna, arriba)
        self._armar_epg(columna)
        meter(placa, columna, True)
        self.add(placa)
        self.set_tooltip_text(nombre)
        self.esperar_guia()


# ------------------------------------------------------------------ pantalla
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
            self._live_cats = {str(cid): _norm_cat(nombre)
                               for cid, nombre in self.groups.get("live", {}).items()}
            self._live_visibles = sorted(
                (r for r in filas if self._cat_norm(r) not in OCULTAS),
                key=lambda r: (self._cat_norm(r) in TEMPORALES, _num(r)))
        return self._live_por_clave

    def _cat_norm(self, row):
        return self._live_cats.get(str(row.get("category_id")), "")

    def _nombre_cat(self, row):
        nombre = self.groups.get("live", {}).get(str(row.get("category_id")))
        return limpiar_categoria(nombre) if nombre else "Canal en vivo"

    def _canales_visibles(self):
        """Todos los canales para clientes, por número; eventos temporales al final."""
        self._indice_live()
        return self._live_visibles

    def _canales_filtrados(self, cat):
        filas = self._canales_visibles()
        if cat == "mis":
            return self._mis_canales()
        if cat in (None, "all"):
            return filas
        return [r for r in filas if cat == str(r.get("category_id"))
                or cat in [str(x) for x in (r.get("category_ids") or [])]]

    def _mis_canales(self):
        por_clave = self._indice_live()
        favoritos = [k for k in reversed(self.state["favoritos"]) if k.startswith("live:")]
        claves = favoritos + [k for k in self.state.get("recientes", []) if k not in favoritos]
        filas = [por_clave[k] for k in claves
                 if k in por_clave and self._cat_norm(por_clave[k]) not in OCULTAS]
        return filas[:max(MAX_MIS_CANALES, len(favoritos))]

    def _recordar_canal(self, row):
        k = clave("live", row)
        recientes = [x for x in self.state.get("recientes", []) if x != k]
        self.state["recientes"] = [k] + recientes[:MAX_RECIENTES - 1]
        self._envivo_foco = k
        self._guardar_estado()

    def _alternar_favorito_live(self, row):
        k = clave("live", row)
        nombre = row.get("name") or "Canal"
        agregado = k not in self.state["favoritos"]
        if agregado:
            self.state["favoritos"].append(k)
            self._notificar(f"{nombre} guardado en Mis canales", "check")
        else:
            self.state["favoritos"].remove(k)
            self._notificar(f"{nombre} salió de Mis canales")
        self._guardar_estado()
        return agregado

    # -------------------------------------------------------------- vista
    def envivo(self):
        self.tab_actual = "TV en vivo"
        self._actualizar_nav("TV en vivo")
        pie = caja(False, 14)
        cuenta = entera(etiqueta(pie, "", "subtitulo"))
        marcador = entera(etiqueta(pie, "", "marcador-numero"))
        marcador.set_no_show_all(True)
        raiz = self._pagina_sin_scroll("TV en vivo", pie=pie)
        if self.catalogo_error and not self.catalogo_cargado:
            estado_error(raiz, "No pudimos cargar los canales", self.catalogo_error,
                         reintentar=self._recargar_catalogo,
                         secundario=lambda: self.go("Mi cuenta"), secundario_texto="Ver tu cuenta")
            self.show_all()
            return
        if not self.catalogo_cargado:
            cuenta.set_text("Cargando canales…")
            hueco = Esqueleto(formas_canales)
            for poner in (hueco.set_margin_start, hueco.set_margin_end):
                poner(e(MARGEN))
            meter(raiz, hueco, True)
            self._asegurar_catalogo()
            self.show_all()
            return

        zona = caja(False, 0)
        meter(raiz, zona, True)
        opciones = self._envivo_categorias()
        cat = self.state.get("envivo_cat", "all")
        if cat not in {o[0] for o in opciones}:
            cat = "all"
        self._envivo_ctx = ctx = {"ticket": self.ticket, "cat": cat, "numero": "",
                                  "numero_timer": None, "guia_timer": None, "cuenta": cuenta,
                                  "marcador": marcador}
        self._riel = Riel(opciones, cat, lambda v: self._envivo_cat(ctx, v))
        self._riel.set_margin_start(e(MARGEN - 12))
        self._riel.set_margin_top(e(16))
        meter(zona, self._riel)
        columna = caja(True, 0)
        meter(zona, columna, True)
        ctx["vacio"] = caja(True, 0)
        meter(columna, ctx["vacio"])
        self._rejilla = lista = RejillaVirtual(
            lambda: FilaCanal(self._envivo_ver, lambda celda: self._envivo_favorito(ctx, celda.row)),
            self._envivo_llenar, lambda _ancho: (1, e(ALTO_FILA)),
            margen=(8, 12, MARGEN - 14, 36), al_mover=lambda: self._envivo_programar_guia(ctx))
        meter(columna, lista, True)
        self._envivo_poner(ctx, self._lugar_de_canal())
        GLib.timeout_add_seconds(30, self._envivo_reloj, ctx)
        self.show_all()

    def _envivo_categorias(self):
        total = {}
        for r in self._canales_visibles():
            for cid in {str(r.get("category_id")), *map(str, r.get("category_ids") or [])}:
                total[cid] = total.get(cid, 0) + 1
        cats = []
        for cid, nombre in self.groups.get("live", {}).items():
            norma = self._live_cats[str(cid)]
            if norma in OCULTAS or not total.get(str(cid)):
                continue
            lugar = PRIMERO.index(norma) if norma in PRIMERO else len(PRIMERO)
            nombre = limpiar_categoria(nombre)
            cats.append((norma in TEMPORALES, lugar, normalizar(nombre), str(cid), nombre))
        return [("mis", "Mis canales", len(self._mis_canales())),
                ("all", "Todos los canales", len(self._canales_visibles())),
                *((cid, nombre, total[cid]) for *_, cid, nombre in sorted(cats))]

    def _envivo_vigente(self, ctx):
        return (getattr(self, "_envivo_ctx", None) is ctx and ctx is not None
                and self.ticket == ctx["ticket"] and not self._en_reproductor
                and self._rejilla is not None)

    def _lugar_de_canal(self):
        return getattr(self, "_envivo_foco", None)

    def _envivo_poner(self, ctx, foco=None):
        """Llena la guía con la categoría elegida, cerca del último canal que se vio."""
        filas = self._canales_filtrados(ctx["cat"])
        self._zap_lista = filas or self._canales_visibles()
        ctx["cuenta"].set_text(cuantos(len(filas), "canal", "canales"))
        for hijo in ctx["vacio"].get_children():
            hijo.destroy()
        if not filas:
            mios = ctx["cat"] == "mis"
            estado_vacio(ctx["vacio"], "estrella" if mios else "tv",
                         "Aquí van tus canales" if mios else "No hay canales en esta categoría",
                         "Guarda los que más ves con la estrella o con la tecla F. También "
                         "aparecen los últimos que viste." if mios else
                         "Prueba con otra categoría o vuelve a todos los canales.",
                         "Ver todos los canales", lambda: self._envivo_cat(ctx, "all"))
            ctx["vacio"].show_all()
        self._rejilla.set_visible(bool(filas))
        self._rejilla.set_no_show_all(not filas)
        indice = next((i for i, r in enumerate(filas) if clave("live", r) == foco), 0) if foco else 0
        self._rejilla.poner(filas, max(0, indice - 2) * e(ALTO_FILA), indice)
        self._envivo_programar_guia(ctx)

    def _envivo_llenar(self, celda, row, _i):
        celda.poner(row, self._nombre_cat(row), clave("live", row) in self.state["favoritos"])
        guardado = self.epg_cache.get(row.get("stream_id"))
        if row.get("epg_channel_id") and guardado and guardado[0] > time.time():
            celda.mostrar_epg(guardado[1], guardado[2])

    def _envivo_cat(self, ctx, valor):
        if not self._envivo_vigente(ctx):
            return
        ctx["cat"] = self.state["envivo_cat"] = valor
        self._guardar_estado()
        self.escenario.preparar("fundido")
        self._riel.elegir(valor)
        self._envivo_poner(ctx)

    # -------------------------------------------------------------- guía
    def _envivo_programar_guia(self, ctx):
        self.quieta()
        if ctx["guia_timer"]:
            GLib.source_remove(ctx["guia_timer"])
        ctx["guia_timer"] = GLib.timeout_add(ESPERA_GUIA_MS, self._envivo_pedir_guia, ctx)

    def _envivo_pedir_guia(self, ctx):
        """Pide la guía solo de los canales que se ven."""
        ctx["guia_timer"] = None
        if self._envivo_vigente(ctx):
            for _i, celda in self._rejilla.visibles():
                if celda.row.get("epg_channel_id") and not celda.actual:
                    self._cargar_epg(celda)
        return False

    def _envivo_reloj(self, ctx):
        if not self._envivo_vigente(ctx):
            return False
        for _i, celda in self._rejilla.visibles():
            if not celda.actualizar_avance():
                # Terminó el programa: se vuelve a pedir la guía de ese canal.
                self.epg_cache.pop(celda.row.get("stream_id"), None)
                self._cargar_epg(celda)
        return True

    # -------------------------------------------------------------- teclado
    def _tecla_envivo(self, evento):
        ctx = getattr(self, "_envivo_ctx", None)
        foco = self.get_focus()
        if not self._envivo_vigente(ctx) or isinstance(foco, Gtk.Entry):
            return False
        k = evento.keyval
        numero = digito(k)
        if numero is not None:
            self._envivo_numero(ctx, ctx["numero"] + numero)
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
        celda = foco.get_parent() if foco is not None else None
        if k in (Gdk.KEY_f, Gdk.KEY_F) and isinstance(celda, FilaCanal):
            self._envivo_favorito(ctx, celda.row)
            return True
        if k == Gdk.KEY_BackSpace:
            return self._envivo_canal_anterior()
        return False

    def _envivo_canal_anterior(self):
        recientes = self.state.get("recientes", [])
        row = self._indice_live().get(recientes[0]) if recientes else None
        if row is None:
            return False
        self._envivo_ver(row)
        return True

    def _envivo_favorito(self, ctx, row):
        agregado = self._alternar_favorito_live(row)
        k = clave("live", row)
        for _i, celda in self._rejilla.visibles():
            if clave("live", celda.row) == k:
                celda.poner_favorito(agregado)
        self._riel.poner_total("mis", len(self._mis_canales()))
        if ctx["cat"] == "mis" and not agregado:
            tenia_foco, indice = self._rejilla.tiene_foco(), self._rejilla.indice
            valor = self._rejilla.get_vadjustment().get_value()
            self._envivo_poner(ctx)
            if self._rejilla.datos:
                self._rejilla.poner(self._rejilla.datos, valor, indice)
                if tenia_foco:
                    self._rejilla.enfocar(indice)
            elif tenia_foco:
                self._riel.enfocar_activa()

    def _envivo_numero(self, ctx, texto):
        ctx["numero"] = texto[:4]
        if ctx["numero_timer"]:
            GLib.source_remove(ctx["numero_timer"])
            ctx["numero_timer"] = None
        ctx["marcador"].set_visible(bool(ctx["numero"]))
        if ctx["numero"]:
            ctx["marcador"].set_text(f"Canal {ctx['numero']}")
            ctx["numero_timer"] = GLib.timeout_add(
                ESPERA_NUMERO_MS, lambda: self._envivo_ir_a_numero(ctx, reproducir=False, solo=True))

    def _envivo_ir_a_numero(self, ctx, reproducir, solo=False):
        numero = ctx["numero"]
        if solo:
            ctx["numero_timer"] = None      # lo llamó el propio temporizador
        if not self._envivo_vigente(ctx) or not numero:
            return False
        self._envivo_numero(ctx, "")
        self._indice_live()
        row = self._live_por_num.get(int(numero))
        if row is None or self._cat_norm(row) in OCULTAS:
            self._notificar(f"No hay canal {numero} en tu lista", "error")
            return False
        if reproducir:
            self._envivo_ver(row)
            return False
        k = clave("live", row)
        if all(clave("live", r) != k for r in self._rejilla.datos):
            self._envivo_cat(ctx, "all")
        self._modo_teclado(True)
        self._rejilla.enfocar(next(i for i, r in enumerate(self._rejilla.datos)
                                   if clave("live", r) == k))
        return False

    # -------------------------------------------------------------- ver
    def _envivo_ver(self, row):
        """Desde la guía, ↑ y ↓ recorren después la categoría elegida."""
        if not self._envivo_vigente(getattr(self, "_envivo_ctx", None)):
            self._zap_lista = self._canales_visibles()
        self._ver_canal(row)

    def _ver_canal(self, row):
        tab = self.tab_actual if self.tab_actual in ("Inicio", "TV en vivo") else None
        consulta = getattr(self, "_consulta", "")
        self._reproducir("live", row, volver=(lambda: self.go(tab)) if tab
                         else lambda: self._volver_a_resultados(consulta))

    def _tira_canales(self, pagina, canales, titulo="Mis canales", lista=None):
        def ver(row):
            self._zap_lista = lista or self._canales_visibles()
            self._ver_canal(row)

        tira = meter(pagina, Tira(titulo, MARGEN, None if lista else lambda: self.go("TV en vivo"),
                                  gap=12))
        placas, ticket = [], self.ticket

        def placa_de(row):
            placa = PlacaCanal(row, ver)
            placas.append(placa)
            if row.get("epg_channel_id"):
                self._cargar_epg(placa)
            return placa

        tira.llenar(canales, placa_de, 5)

        def reloj():
            if ticket != self.ticket or self._en_reproductor:
                return False
            for placa in placas:
                if placa.get_parent() is not None and not placa.actualizar_avance():
                    self.epg_cache.pop(placa.row.get("stream_id"), None)
                    self._cargar_epg(placa)
            return True

        GLib.timeout_add_seconds(30, reloj)


def _norm_cat(nombre):
    """«TEST (NO USAR)» → «test no usar»: sin acentos, signos ni espacios dobles."""
    return " ".join(re.sub(r"[^a-z0-9ñ]+", " ", normalizar(nombre)).split())
