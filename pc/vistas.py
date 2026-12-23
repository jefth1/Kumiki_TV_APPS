"""Inicio, Películas y series, y búsqueda."""
import time
from datetime import datetime
from threading import Thread

from gi.repository import GLib, Gtk

from armazon import MARGEN, SECCIONES
from comun import TABS
from componentes import (Esqueleto, Pendiente, Segmentos, TarjetaPoster, Tira, angosta, boton,
                         boton_icono, caja, clases, en_rejilla, entera, estado_error, estado_vacio,
                         etiqueta, formas_carteles, menu_opciones, meter,
                         poner_clase, rejilla, sin_autodesplazar)
from medidas import e
from movimiento import Desplazamiento
from util import (clave, duracion_legible, limpiar_categoria, normalizar,
                  titulo_visible)
from virtual import RejillaVirtual

DIAS = ("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
MESES = ("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre",
         "octubre", "noviembre", "diciembre")
CINE = (("Películas", "Películas"), ("Series", "Series"), ("A medias", "A medias"),
        ("Mi lista", "Mi lista"))
ORDENES = ("Recientes", "De la A a la Z", "Mejor calificadas")
NOVEDADES = 24


def fecha_de_hoy():
    ahora = datetime.now()
    return f"{DIAS[ahora.weekday()].capitalize()} {ahora.day} de {MESES[ahora.month - 1]}  ·  {ahora:%H:%M}"


def cuantos(n, uno, varios):
    return f"{n:,} {uno if n == 1 else varios}"


class Riel(Gtk.ScrolledWindow):
    """Las categorías, a la izquierda de la lista."""

    ANCHO = 226

    def __init__(self, opciones, activa, al_elegir):
        super().__init__()
        self.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)
        self.set_can_focus(False)
        self.set_size_request(e(self.ANCHO), -1)
        lista = caja(True, 2)
        lista.set_margin_end(e(8))
        lista.set_margin_bottom(e(24))
        self.botones, self._totales = {}, {}
        self.activa = activa
        for valor, nombre, total in opciones:
            b = clases(Gtk.Button(), "categoria")
            fila = caja(False, 8)
            meter(fila, angosta(etiqueta(None, nombre, tooltip=nombre)), True)
            if total is not None:
                self._totales[valor] = entera(etiqueta(fila, f"{total:,}", "numero"))
            b.add(fila)
            b.connect("clicked", lambda _w, v=valor: al_elegir(v))
            poner_clase(b, "active", valor == activa)
            self.botones[valor] = meter(lista, b)
        self.add(lista)
        sin_autodesplazar(self)
        self.suave = Desplazamiento(self)

    def elegir(self, valor):
        self.activa = valor
        for v, b in self.botones.items():
            poner_clase(b, "active", v == valor)

    def poner_total(self, valor, total):
        self._totales[valor].set_text(f"{total:,}")

    def enfocar_activa(self):
        b = self.botones.get(self.activa) or next(iter(self.botones.values()), None)
        if b is not None:
            b.grab_focus()
        return b is not None


class VistasMixin:
    # ------------------------------------------------------------------ inicio
    def home(self):
        self.tab_actual = "Inicio"
        self._actualizar_nav("Inicio")
        pagina = self._pagina("¿Qué quieres ver?", fecha_de_hoy(), margen=0)
        ticket = self.ticket

        def reloj():
            if ticket != self.ticket or self._banda_sub is None:
                return False
            self._banda_sub.set_text(fecha_de_hoy())
            return True

        GLib.timeout_add_seconds(20, reloj)
        if self.catalogo_error and not self.catalogo_cargado:
            estado_error(pagina, "No pudimos cargar tu catálogo", self.catalogo_error,
                         reintentar=self._recargar_catalogo,
                         secundario=lambda: self.go("Mi cuenta"), secundario_texto="Ver tu cuenta")
        elif not self.catalogo_cargado:
            hueco = Esqueleto(lambda w, h: ((e(MARGEN), e(4), e(200), e(20), e(10)),
                                            *((e(MARGEN) + i * e(408), e(44), e(396), e(166), e(14))
                                              for i in range(4)),
                                            (e(MARGEN), e(250), e(180), e(20), e(10)),
                                            *((e(MARGEN) + i * e(170), e(290), e(158), e(237), e(12))
                                              for i in range(14))), e(560))
            meter(pagina, hueco)
            self._asegurar_catalogo()
        else:
            self._home_contenido(pagina)
        self.show_all()
        self._volver_a_su_lugar("Inicio")

    def _home_contenido(self, pagina):
        pendientes = self._continuar(12)
        canales = self._mis_canales()
        if not pendientes and not canales:
            self._primer_uso(pagina)
        if pendientes:
            tira = meter(pagina, Tira("Seguir viendo", MARGEN,
                                      lambda: self.go("A medias"), gap=14))
            for item in pendientes:
                tira.agregar(self._pendiente(item))
        if canales:
            self._tira_canales(pagina, canales)
        vistos = {i["llave"] for i in pendientes}
        for tipo, titulo, tab in (("movie", "Películas nuevas", "Películas"),
                                  ("series", "Series con novedades", "Series")):
            nuevas = [r for r in self.catalogo.ordenadas(tipo, 0)[:NOVEDADES + 12]
                      if clave(tipo, r) not in vistos][:NOVEDADES]
            if not nuevas:
                continue
            # La tarjeta trae 6 px de aire para el foco: la tira empieza esos px antes.
            tira = meter(pagina, Tira(titulo, MARGEN, lambda t=tab: self.go(t), gap=4))
            tira.fila.set_margin_start(e(MARGEN - 7))
            tira.llenar(nuevas, self._tarjeta(tipo))

    def _tarjeta(self, tipo):
        return lambda fila: TarjetaPoster(self._abrir_tarjeta, TarjetaPoster.ANCHO).poner(tipo, fila)

    def _primer_uso(self, pagina):
        zona = caja(True, 16)
        zona.set_margin_start(e(MARGEN))
        zona.set_margin_end(e(MARGEN))
        etiqueta(zona, "Aquí podrás retomar tus películas y series, y tener a la mano tus canales.",
                 "muted", wrap=True)
        fila = caja(False, 12)
        boton(fila, "Ver TV en vivo", lambda: self.go("TV en vivo"), "primary grande",
              icono_nombre="tv")
        boton(fila, "Ver películas y series", lambda: self.go("Películas"), "tonal grande",
              icono_nombre="cine")
        meter(zona, fila)
        meter(pagina, zona)

    # ------------------------------------------------------------------ a medias
    def _pendiente(self, item):
        return Pendiente(item, self._abrir_continuar, self._ver_ficha_pendiente,
                         self._quitar_pendiente)

    def _abrir_continuar(self, item):
        tab = self.tab_actual
        serie = self._serie_de_fila(item["row"]) if item["kind"] == "episode" else None
        self._reproducir(item["kind"], item["row"], resume=True, serie=serie,
                         temporada=item["row"].get("season"), volver=lambda: self.go(tab))

    def _ver_ficha_pendiente(self, item):
        tipo = "series" if item["kind"] == "episode" else "movie"
        row = self._fila_por_clave(tipo, item["row"]) if tipo == "movie" \
            else self._serie_de_fila(item["row"])
        if row is None:
            self._notificar("Este título ya no está en el catálogo", "error")
            return
        self.detail(tipo, row)

    def _quitar_pendiente(self, item):
        self.state["progreso"].pop(item["llave"], None)
        self._guardar_estado()
        self._notificar("Quitado de Seguir viendo", "check")
        self._refrescar_vista()

    def _continuar(self, limite=None):
        items = []
        for orden, (llave, valor) in enumerate((self.state.get("progreso") or {}).items()):
            if not isinstance(valor, dict):
                continue
            kind, row = valor.get("kind"), valor.get("row")
            if kind not in ("movie", "episode") or not isinstance(row, dict):
                continue
            try:
                segundos = int(valor.get("seconds") or 0)
                duracion = int(valor.get("duration") or 0)
            except (TypeError, ValueError):
                continue
            if segundos < 20 or (duracion and segundos >= duracion - 30):
                continue
            items.append((int(valor.get("updated") or 0), orden, llave, kind, dict(row),
                          segundos, duracion))
        items.sort(reverse=True, key=lambda x: x[:2])
        # El proveedor repite títulos (audio latino, subtitulado…): se muestra
        # solo la versión vista más recientemente, y un capítulo por serie.
        unicos, vistos = [], set()
        for _, _, llave, kind, row, segundos, duracion in items:
            firma = (kind, normalizar(row.get("series_name") if kind == "episode"
                                      else row.get("name")))
            if firma in vistos:
                continue
            vistos.add(firma)
            actual = self._fila_por_clave(kind, row) or {}
            for campo in ("name", "cover", "stream_icon", "movie_image", "year", "series_name",
                          "season", "episode_num", "series_id", "container_extension", "rating"):
                if not row.get(campo) and actual.get(campo):
                    row[campo] = actual[campo]
            restante = (f"Quedan {duracion_legible(duracion - segundos)}" if duracion
                        else f"Vas en el minuto {segundos // 60}")
            if kind == "episode":
                titulo = titulo_visible({"name": row.get("series_name")}, "Serie")
                restante = f"T{row.get('season') or '?'} E{row.get('episode_num') or '?'}  ·  {restante}"
            else:
                titulo = titulo_visible(row, "Película")
            items_cartel = (actual.get("cover") or actual.get("stream_icon") or row.get("cover")
                            or row.get("stream_icon"))
            unicos.append({"kind": kind, "row": row, "llave": llave, "titulo": titulo,
                           "meta": restante, "cartel": items_cartel,
                           "fraccion": segundos / duracion if duracion else None})
            if limite and len(unicos) >= limite:
                break
        return unicos

    # ------------------------------------------------------------------ películas y series
    def library(self, tab):
        """Una sola pantalla con cuatro pestañas: al cambiar entre ellas no se rearma."""
        self.tab_actual = self._cine_tab = tab
        self._actualizar_nav(tab)
        ctx = self._cine
        if ctx and ctx["ticket"] == self.ticket and self.catalogo_cargado:
            self._anotar_lugar()
            self._vista = tab
            self.escenario.preparar("zona")
            ctx["segmentos"].elegir(tab)
            self._llenar_cine(ctx, tab)
            return
        segmentos = Segmentos(CINE, tab, self.go)
        segmentos.set_margin_top(e(4 if self._compacto else 8))
        raiz = self._pagina_sin_scroll("Películas y series", pie=segmentos)
        zona = caja(False, 0)
        meter(raiz, zona, True)
        self._cine = ctx = {"ticket": self.ticket, "tab": tab, "segmentos": segmentos,
                            "zona": zona}
        if self.catalogo_error and not self.catalogo_cargado:
            estado_error(zona, "No pudimos cargar el catálogo", self.catalogo_error,
                         reintentar=self._recargar_catalogo,
                         secundario=lambda: self.go("Mi cuenta"), secundario_texto="Ver tu cuenta")
        elif not self.catalogo_cargado:
            self._cine = None
            hueco = Esqueleto(formas_carteles(lambda w: max(3, w // e(190))))
            for poner in (hueco.set_margin_start, hueco.set_margin_end):
                poner(e(MARGEN))
            hueco.set_margin_top(e(20))
            meter(zona, hueco, True)
            self._asegurar_catalogo()
        else:
            self._llenar_cine(ctx, tab)
        self.show_all()

    def _llenar_cine(self, ctx, tab):
        ctx["tab"] = tab
        self._rejilla = self._riel = None
        for hijo in ctx["zona"].get_children():
            hijo.destroy()
        if tab == "A medias":
            self._llenar_a_medias(ctx["zona"])
        elif tab == "Mi lista":
            self._llenar_mi_lista(ctx["zona"])
        else:
            self._llenar_catalogo(ctx["zona"], tab)
        ctx["zona"].show_all()

    def _llenar_catalogo(self, zona, tab):
        tipo = TABS[tab][0]
        filtro = self.filtros.setdefault(tab, {"cat": "all", "order": 0})
        cajones = self.catalogo.por_categoria[tipo]
        opciones = [("all", "Todas", len(self.rows[tipo]))]
        opciones += [(cid, limpiar_categoria(nombre), len(cajones[cid]))
                     for cid, nombre in self.groups.get(tipo, {}).items() if cajones.get(cid)]
        if filtro["cat"] not in {o[0] for o in opciones}:
            filtro["cat"] = "all"

        self._riel = Riel(opciones, filtro["cat"], lambda v: self._set_filtro(tab, "cat", v))
        self._riel.set_margin_start(e(MARGEN - 12))
        self._riel.set_margin_top(e(16))
        meter(zona, self._riel)

        columna = caja(True, 6)
        columna.set_margin_start(e(16))
        meter(zona, columna, True)
        cabecera = caja(False, 8)
        cabecera.set_margin_top(e(12))
        cabecera.set_margin_end(e(MARGEN))
        self._cine_nombre = etiqueta(cabecera, "", "seccion")
        self._cine_total = etiqueta(cabecera, "", "numero muted")
        self._cine_total.set_margin_start(e(6))
        meter(cabecera, caja(), True)
        self._cine_orden = caja()
        meter(cabecera, self._cine_orden)
        boton_icono(cabecera, "reiniciar", self._recargar_catalogo, "Actualizar catálogo")
        meter(columna, cabecera)

        self._rejilla = self._rejilla_posters(tipo)
        meter(columna, self._rejilla, True)
        lugar = self._lugares.get((tab, filtro["cat"], filtro["order"]), (0, 0))
        self._aplicar_filtro(tab, *lugar)

    def _rejilla_posters(self, tipo=None):
        def medir(ancho):
            columnas = max(2, round(ancho / e(186)))
            celda = (ancho - e(8) * (columnas - 1)) // columnas
            return columnas, TarjetaPoster.alto(celda)

        def llenar(tarjeta, dato, _i):
            tarjeta.poner(*(dato if tipo is None else (tipo, dato)))

        return RejillaVirtual(lambda: self._mostrada(TarjetaPoster(self._abrir_tarjeta)), llenar,
                              medir, hueco=(8, 8), margen=(0, 8, MARGEN - 6, 36))

    @staticmethod
    def _mostrada(widget):
        widget.show_all()
        return widget

    def _aplicar_filtro(self, tab, valor=0, indice=0):
        tipo, filtro = TABS[tab][0], self.filtros[tab]
        filas = self.catalogo.filtrar(tipo, filtro["cat"], filtro["order"])
        nombre = self.groups.get(tipo, {}).get(filtro["cat"])
        self._cine_nombre.set_text(limpiar_categoria(nombre) if nombre else
                                   "Todas las películas" if tipo == "movie" else "Todas las series")
        self._cine_total.set_text(f"{len(filas):,}")
        for hijo in self._cine_orden.get_children():
            hijo.destroy()
        menu_opciones(self._cine_orden, ORDENES[filtro["order"]],
                      [(texto, i) for i, texto in enumerate(ORDENES)],
                      lambda v: self._set_filtro(tab, "order", v), clase="ghost",
                      activo=filtro["order"], tooltip="Ordenar")
        self._cine_orden.show_all()
        self._rejilla.poner(filas, valor, indice)

    def _set_filtro(self, tab, campo, valor):
        self._anotar_lugar()
        self.filtros[tab][campo] = valor
        self.escenario.preparar("fundido")
        if campo == "cat":
            self._riel.elegir(valor)
        self._aplicar_filtro(tab)

    def _llenar_a_medias(self, zona):
        items = self._continuar()
        if not items:
            estado_vacio(zona, "medias", "Aquí queda lo que dejes a medias",
                         "Cuando salgas de una película o un capítulo, podrás seguir donde ibas.",
                         "Ver películas", lambda: self.go("Películas"))
            return
        self._en_pagina(zona, [self._pendiente(i) for i in items], 1, 4, 14, 14)

    def _llenar_mi_lista(self, zona):
        por_clave = {clave(t, r): (t, r) for t in ("movie", "series") for r in self.rows[t]} \
            if self.state["favoritos"] else {}
        filas = [por_clave[k] for k in reversed(self.state["favoritos"]) if k in por_clave]
        if not filas:
            estado_vacio(zona, "guardado", "Tu lista está vacía",
                         "Abre una película o serie y elige «Mi lista» para guardarla aquí.",
                         "Ver películas", lambda: self.go("Películas"))
            return
        self._rejilla = self._rejilla_posters()
        self._rejilla.set_margin_start(e(MARGEN - 6))
        self._rejilla.set_margin_top(e(8))
        meter(zona, self._rejilla, True)
        self._rejilla.poner(filas, *self._lugares.get(("Mi lista", None, None), (0, 0)))

    @staticmethod
    def _en_pagina(zona, widgets, minimo, maximo, fila, columna):
        scroll = Gtk.ScrolledWindow()
        scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)
        scroll.set_can_focus(False)
        flow = rejilla(minimo, maximo, fila, columna)
        for poner in (flow.set_margin_start, flow.set_margin_end, flow.set_margin_bottom):
            poner(e(MARGEN))
        flow.set_margin_top(e(20))
        for widget in widgets:
            en_rejilla(flow, widget)
        scroll.add(flow)
        sin_autodesplazar(scroll)
        scroll.suave = Desplazamiento(scroll)
        meter(zona, scroll, True)

    def _abrir_tarjeta(self, kind, row, cartel=None):
        if kind == "live":
            self._envivo_ver(row)
        else:
            self.detail(kind, row, cartel)

    # ------------------------------------------------------------------ volver a donde ibas
    def _anotar_lugar(self):
        """Guarda por dónde iba la lista de esta pantalla."""
        vista, lista = self._vista, self._rejilla
        if self._en_reproductor or self._detalle_actual:
            return
        self._focos[vista] = getattr(self.get_focus(), "llave", None)
        if vista == "Inicio" and self._scroll is not None:
            self._lugares["Inicio"] = self._scroll.get_vadjustment().get_value()
        elif vista in SECCIONES and lista is not None and lista.datos and lista.get_mapped():
            filtro = self.filtros.get(vista) or {}
            self._lugares[(vista, filtro.get("cat"), filtro.get("order"))] = (
                lista.get_vadjustment().get_value(), lista.indice)

    def _volver_a_su_lugar(self, tab):
        valor = self._lugares.pop(tab, 0)
        if not valor or self._scroll is None:
            return
        scroll = self._scroll

        def poner(*_):
            adj = scroll.get_vadjustment()
            if adj.get_upper() > adj.get_page_size():
                scroll.disconnect(ident)
                scroll.suave.ir(valor, suave=False)

        ident = scroll.connect_after("size-allocate", poner)

    # ------------------------------------------------------------------ búsqueda
    def results(self, consulta):
        consulta = str(consulta or "").strip()
        nueva = (self._vista != "Buscar" or self._detalle_actual or self._en_reproductor
                 or self._zona_busqueda is None)
        self.tab_actual = "Buscar"
        self._actualizar_nav("Buscar")
        self._consulta = consulta
        if nueva:
            pagina = self._pagina(f"«{consulta}»", "Buscando…", margen=0)
            self._zona_busqueda = pagina
            self.show_all()
        self._banda_titulo.set_text(f"«{consulta}»")
        if not self.catalogo_cargado:
            if self.catalogo_error:
                self._mostrar_resultados(consulta, None)
            else:
                self._asegurar_catalogo(lambda: self.tab_actual == "Buscar"
                                        and self.results(self._consulta))
            return
        catalogo, ticket = self.catalogo, self.ticket

        def trabajo():
            hallados = catalogo.buscar(consulta)
            GLib.idle_add(lambda: ticket == self.ticket and consulta == self._consulta
                          and self._mostrar_resultados(consulta, hallados) and False)

        Thread(target=trabajo, daemon=True).start()

    def _mostrar_resultados(self, consulta, hallados):
        pagina = self._zona_busqueda
        for hijo in pagina.get_children():
            hijo.destroy()
        if hallados is None:
            self._banda_sub.set_text("")
            estado_error(pagina, "No pudimos buscar", self.catalogo_error,
                         reintentar=self._recargar_catalogo)
            pagina.show_all()
            return
        total = sum(len(v) for v in hallados.values())
        self._banda_sub.set_text(cuantos(total, "resultado", "resultados"))
        if not total:
            estado_vacio(pagina, "buscar", "No hay resultados",
                         f"No encontramos «{consulta}». Prueba con menos palabras o revisa "
                         "cómo está escrito.", "Borrar búsqueda", self._limpiar_busqueda)
        for tipo, titulo in (("live", "Canales"), ("movie", "Películas"), ("series", "Series")):
            filas = hallados[tipo][:40]
            if not filas:
                continue
            if tipo == "live":
                self._tira_canales(pagina, filas, titulo, lista=filas)
                continue
            tira = meter(pagina, Tira(f"{titulo}  ·  {len(hallados[tipo]):,}", MARGEN, gap=4))
            tira.fila.set_margin_start(e(MARGEN - 7))
            tira.llenar(filas, self._tarjeta(tipo))
        self._scroll.suave.ir(0, suave=False)
        pagina.show_all()

    def _volver_a_resultados(self, consulta):
        self._poner_busqueda(consulta)
        self.results(consulta)

    # ------------------------------------------------------------------ utilidades
    def _fila_por_clave(self, kind, row):
        if kind == "episode":
            return self._serie_de_fila(row)
        campo = "series_id" if kind == "series" else "stream_id"
        ident = str(row.get(campo) or row.get("id"))
        return next((r for r in self.rows.get(kind, []) if str(r.get(campo)) == ident), None)

    def _serie_de_fila(self, row):
        ident = row.get("series_id")
        if ident:
            serie = next((r for r in self.rows.get("series", [])
                          if str(r.get("series_id")) == str(ident)), None)
            if serie:
                return serie
        nombre = normalizar(row.get("series_name"))
        return next((r for r in self.rows.get("series", [])
                     if nombre and normalizar(r.get("name")) == nombre), None)

    def _cargar_epg(self, tarjeta):
        """Pide qué pasa ahora en ese canal; tarjeta.row dice de cuál se trata."""
        from servicio import programa_actual
        row = tarjeta.row
        canal = row.get("stream_id")
        guardado = self.epg_cache.get(canal)
        if guardado and guardado[0] > time.time():
            tarjeta.mostrar_epg(guardado[1], guardado[2])
            return
        api = self.api

        def aplicar(actual, siguiente, bien):
            # La tarjeta pudo reutilizarse para otro canal mientras llegaba la guía.
            if tarjeta.row is row and tarjeta.get_parent() is not None:
                if bien:
                    tarjeta.mostrar_epg(actual, siguiente)
                else:
                    tarjeta.mostrar_error()
            return False

        def trabajo():
            try:
                datos = api.pedir("get_short_epg", stream_id=canal, limit=6)
            except Exception:  # noqa: BLE001
                self.epg_cache[canal] = (time.time() + 300, None, None)
                GLib.idle_add(aplicar, None, None, False)
                return
            actual, siguiente = programa_actual((datos or {}).get("epg_listings") or [])
            self.epg_cache[canal] = (time.time() + 600, actual, siguiente)
            GLib.idle_add(aplicar, actual, siguiente, True)

        self.epg_pool.submit(trabajo)
