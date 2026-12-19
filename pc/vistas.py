"""Vistas de Inicio, catálogos y búsqueda."""
from datetime import date, datetime
import math
import time
from gi.repository import Gtk, GLib

from servicio import programa_actual
from util import (coincide, normalizar, clave, orden_value, rating,
                  formatear_tiempo, recortar, limpiar_categoria, duracion_legible,
                  anio_de, titulo_visible)
from componentes import (caja, meter, etiqueta, boton, boton_icono, icono,
                         separador, seccion, estado_vacio, estado_error,
                         estado_cargando, esqueleto_grid, TarjetaPoster,
                         TarjetaAncha, TarjetaLive, menu_opciones, rejilla)
from carteles import Cartel
from comun import TABS, PAGINA


class VistasMixin:
    # ------------------------------------------------------------------ inicio
    def home(self):
        self.tab_actual = "Inicio"
        self._actualizar_nav("Inicio")
        pagina = self._pagina()
        if self.catalogo_error:
            estado_error(
                pagina, "No pudimos cargar tu catálogo", self.catalogo_error,
                reintentar=self._recargar_catalogo,
                secundario=lambda: self.go("Mi cuenta"),
                secundario_texto="Revisar cuenta",
            )
            self.show_all()
            return
        if not self.catalogo_cargado:
            self._esqueleto_home(pagina)
            self._asegurar_catalogo()
            self.show_all()
            return
        self._home_contenido(pagina)
        self.show_all()

    def _esqueleto_home(self, pagina):
        hero = Gtk.Box()
        hero.get_style_context().add_class("skeleton")
        hero.set_size_request(-1, 360)
        meter(pagina, hero)
        etiqueta(pagina, "Cargando tu catálogo…", "muted")
        fila = caja(False, 14)
        fila.set_homogeneous(True)
        for _ in range(3):
            bloque = Gtk.Box()
            bloque.get_style_context().add_class("skeleton")
            bloque.set_size_request(-1, 150)
            meter(fila, bloque, True)
        meter(pagina, fila)
        esqueleto_grid(pagina, 1, 5, 130)

    def _home_contenido(self, pagina):
        destacado = self._destacado()
        if destacado:
            self._hero(pagina, destacado)

        continuar = self._continuar()
        if continuar:
            self._seccion_accion(pagina, "Continuar viendo", "", None)
            self._fila_ancha(pagina, continuar)
        else:
            picks = self._picks()
            if picks:
                self._seccion_accion(pagina, "Para ver hoy", "", None)
                self._fila_ancha(pagina, picks)

        self._mis_canales_inicio(pagina)

    def _destacado(self):
        """Cambia cada día: uno de los 40 estrenos recientes mejor valorados."""
        peliculas = [r for r in self.rows.get("movie", [])
                     if (r.get("cover") or r.get("stream_icon")) and r.get("plot")]
        recientes = sorted((r for r in peliculas if rating(r) >= 6.5),
                           key=orden_value, reverse=True)[:40]
        if recientes:
            return recientes[date.today().toordinal() % len(recientes)]
        if not peliculas:
            return None
        return max(peliculas, key=lambda r: (rating(r), orden_value(r)))

    def _hero(self, pagina, row):
        capa = Gtk.Overlay()
        fondo = Cartel(self._fondo(row, True), height=380, radius=18,
                       fit="cover", max_px=1600, scrim="hero")
        capa.add(fondo)
        self._pedir_fondo_panoramico(row, fondo)

        contenido = caja(False, 26, margen=34, clase="hero-content")
        contenido.set_halign(Gtk.Align.FILL)
        contenido.set_valign(Gtk.Align.FILL)

        texto = caja(True, 10)
        texto.set_size_request(520, -1)
        texto.set_valign(Gtk.Align.CENTER)
        etiqueta(texto, titulo_visible(row), "hero-title", wrap=True, lineas=2,
                 max_chars=28)
        etiqueta(texto, self._meta_destacado(row), "hero-meta")
        sinopsis = recortar(row.get("plot") or "", 260)
        if sinopsis:
            etiqueta(texto, sinopsis, "hero-plot", wrap=True, lineas=3, max_chars=64)
        acciones = caja(False, 9)
        progreso = self.state["progreso"].get(clave("movie", row))
        if progreso and progreso.get("seconds", 0) > 30:
            boton(acciones, "Reanudar · " + formatear_tiempo(progreso["seconds"], horas=False),
                  lambda: self._reproducir("movie", row, resume=True,
                                           volver=lambda: self.go("Inicio")),
                  "primary", icono_nombre="media-playback-start-symbolic")
        else:
            boton(acciones, "Reproducir",
                  lambda: self._reproducir("movie", row, resume=True,
                                           volver=lambda: self.go("Inicio")),
                  "primary", icono_nombre="media-playback-start-symbolic")
        self._boton_favorito(acciones, "movie", row)
        boton(acciones, "Ver ficha", lambda: self.detail("movie", row), "ghost")
        meter(texto, acciones)
        meter(contenido, texto, False)

        if row.get("cover") or row.get("stream_icon"):
            marco = caja(False, 0, "poster-shadow")
            marco.set_size_request(162, 232)
            marco.set_valign(Gtk.Align.CENTER)
            marco.add(Cartel(row.get("cover") or row.get("stream_icon"),
                             height=232, radius=14, max_px=520, width=162))
            contenido.pack_end(marco, False, False, 0)

        capa.add_overlay(contenido)
        meter(pagina, capa)

    def _pedir_fondo_panoramico(self, row, cartel):
        """Las listas no traen fondo panorámico: se pide a la ficha y se cambia."""
        if self._fondo(row, True) != (row.get("cover") or row.get("stream_icon")
                                      or row.get("movie_image")):
            return
        ident = row.get("stream_id")
        if not ident or not self.api:
            return

        def aplicar(datos):
            if not isinstance(datos, dict):
                return
            self.movie_cache[str(ident)] = datos
            info = datos.get("info") or {}
            fondo = info.get("backdrop_path") if isinstance(info, dict) else None
            if isinstance(fondo, list):
                fondo = fondo[0] if fondo else None
            if isinstance(fondo, str) and fondo.startswith("https://") \
                    and cartel.get_parent() is not None:
                cartel.cambiar(fondo)

        guardado = self.movie_cache.get(str(ident))
        if guardado:
            aplicar(guardado)
            return
        api = self.api
        self._hilo(lambda: api.pedir("get_vod_info", vod_id=ident), aplicar,
                   lambda _m: None)

    def _meta_destacado(self, row):
        partes = []
        anio = anio_de(row)
        if anio.isdigit():
            partes.append(anio)
        genero = str(row.get("genre") or "").split(",")[0].strip()
        if genero:
            partes.append(genero)
        nota = rating(row)
        if nota:
            partes.append(f"★ {nota:.1f}")
        return "   ·   ".join(partes)

    def _fondo(self, row, ancho=False):
        backdrop = row.get("backdrop_path")
        if isinstance(backdrop, list) and backdrop:
            return backdrop[0]
        if isinstance(backdrop, str) and backdrop.startswith("http"):
            return backdrop
        return row.get("cover") or row.get("stream_icon") or row.get("movie_image")

    def _seccion_accion(self, pagina, titulo, texto, fn):
        fila = caja(False, 10)
        etiqueta(fila, titulo, "section")
        meter(fila, caja(False, 0), True)
        if texto and fn:
            boton(fila, texto, fn, "ghost")
        meter(pagina, fila)
        return fila

    def _fila_ancha(self, pagina, items):
        fila = caja(False, 14)
        fila.set_homogeneous(True)
        for item in items:
            tarjeta = TarjetaAncha(item, self._abrir_continuar)
            meter(fila, tarjeta, True)
        meter(pagina, fila)

    def _abrir_continuar(self, item):
        self._reproducir(item["kind"], item["row"], resume=True,
                         volver=lambda: self.go("Inicio"))

    def _continuar(self):
        progreso = self.state.get("progreso") or {}
        items = []
        for orden, (llave, valor) in enumerate(progreso.items()):
            if not isinstance(valor, dict):
                continue
            kind = valor.get("kind")
            row = valor.get("row")
            if kind not in ("movie", "episode") or not isinstance(row, dict):
                continue
            try:
                segundos = int(valor.get("seconds") or 0)
                duracion = int(valor.get("duration") or 0)
            except (TypeError, ValueError):
                continue
            if segundos < 20 or (duracion and segundos >= duracion - 30):
                continue
            row = dict(row)
            actual = self._fila_por_clave(kind, row)
            if actual:
                for campo in ("name", "cover", "stream_icon", "movie_image",
                              "year", "series_name", "season", "episode_num",
                              "series_id", "container_extension", "plot",
                              "genre", "rating", "duration"):
                    if not row.get(campo) and actual.get(campo):
                        row[campo] = actual.get(campo)
            if kind == "episode":
                titulo = row.get("series_name") or "Serie"
                numero = str(row.get("episode_num") or "?").zfill(2)
                meta = f"T{row.get('season') or '?'} E{numero}  ·  {row.get('name') or ''}"
                fondo = self._fondo(row, True)
                if not fondo:
                    serie = self._serie_de_fila(row)
                    fondo = self._fondo(serie or {}, True)
            else:
                titulo = titulo_visible(row, "Película")
                partes = [anio_de(row), "Película"]
                meta = "  ·  ".join(p for p in partes if p)
                fondo = self._fondo(row, True)
            fraccion = (segundos / duracion) if duracion else 0.0
            restante = (f"Quedan {duracion_legible(duracion - segundos)}"
                        if duracion else f"Vas en el minuto {segundos // 60}")
            items.append({
                "kind": kind, "row": row, "titulo": titulo, "meta": meta,
                "fondo": fondo, "fraccion": fraccion, "restante": restante,
                "_orden": int(valor.get("updated") or 0) * 100000 + orden,
            })
        items.sort(key=lambda x: x["_orden"], reverse=True)
        # El proveedor repite títulos (audio latino, subtitulado…): se muestra
        # solo la versión vista más recientemente.
        unicos, vistos = [], set()
        for item in items:
            row = item["row"]
            if item["kind"] == "episode":
                firma = ("episode", normalizar(row.get("series_name")),
                         str(row.get("season")), str(row.get("episode_num")))
            else:
                firma = ("movie", normalizar(row.get("name")))
            if firma in vistos:
                continue
            vistos.add(firma)
            unicos.append(item)
        return unicos[:3]

    def _picks(self):
        """Sin nada que continuar: estrenos bien valorados (serie, película, serie),
        sin repetir el destacado del día."""
        destacado = self._destacado()
        vistos = {clave("movie", destacado)} if destacado else set()
        fuentes = {}
        for kind in ("series", "movie"):
            filas = [r for r in self.rows.get(kind, [])
                     if r.get("cover") and rating(r) >= 6.5]
            filas.sort(key=orden_value, reverse=True)
            if not filas:
                filas = sorted((r for r in self.rows.get(kind, []) if r.get("cover")),
                               key=rating, reverse=True)
            fuentes[kind] = iter(filas[:60])
        items = []
        for kind in ("series", "movie", "series"):
            for row in fuentes[kind]:
                llave = clave(kind, row)
                if llave not in vistos:
                    vistos.add(llave)
                    items.append(self._item_ancho(kind, row))
                    break
        return items

    def _item_ancho(self, kind, row):
        return {
            "kind": kind, "row": row, "titulo": titulo_visible(row),
            "meta": "  ·  ".join(p for p in [anio_de(row),
                                             "Serie" if kind == "series" else "Película"] if p),
            "fondo": self._fondo(row, True), "fraccion": None, "restante": "",
        }

    def _cargar_epg(self, tarjeta):
        canal = tarjeta.row.get("stream_id")
        if canal is None:
            tarjeta.mostrar_error()
            return
        guardado = self.epg_cache.get(canal)
        if guardado and guardado[0] > time.time():
            tarjeta.mostrar_epg(guardado[1], guardado[2])
            return
        api = self.api

        def trabajo():
            try:
                datos = api.pedir("get_short_epg", stream_id=canal, limit=6)
            except Exception:  # noqa: BLE001
                self.epg_cache[canal] = (time.time() + 300, None, None)
                GLib.idle_add(tarjeta.mostrar_error)
                return
            actual, siguiente = programa_actual((datos or {}).get("epg_listings") or [])
            self.epg_cache[canal] = (time.time() + 600, actual, siguiente)
            GLib.idle_add(self._epg_aplicar, tarjeta, actual, siguiente)

        self.epg_pool.submit(trabajo)

    @staticmethod
    def _epg_aplicar(tarjeta, actual, siguiente):
        if tarjeta.get_parent() is not None:
            tarjeta.mostrar_epg(actual, siguiente)
        return False

    # ------------------------------------------------------------------ catálogos
    def library(self, tab):
        self.tab_actual = tab
        self._actualizar_nav(tab)
        pagina = self._pagina()
        if self.catalogo_error:
            estado_error(
                pagina, "No pudimos cargar el catálogo", self.catalogo_error,
                reintentar=self._recargar_catalogo,
                secundario=lambda: self.go("Mi cuenta"),
                secundario_texto="Revisar cuenta",
            )
            self.show_all()
            return
        if not self.catalogo_cargado:
            etiqueta(pagina, tab, "title")
            etiqueta(pagina, "Cargando catálogo…", "muted")
            esqueleto_grid(pagina, 2, 6, 240)
            self._asegurar_catalogo()
            self.show_all()
            return
        self._library_contenido(pagina, tab)
        self.show_all()

    def _library_contenido(self, pagina, tab):
        kind = TABS[tab][0]
        total = len(self.rows.get(kind, []))
        filtro = self.filtros.setdefault(tab, {"cat": "all", "order": 0, "page": 0})

        cabecera = caja(False, 16)
        izquierda = caja(True, 4)
        etiqueta(izquierda, tab, "title")
        minutos = max(0, int((time.time() - (self.catalogo_ts or time.time())) / 60))
        actualizado = ("hace un momento" if minutos < 1 else
                       "hace 1 minuto" if minutos == 1 else f"hace {minutos} minutos")
        etiqueta(izquierda, f"{total:,} títulos  ·  Catálogo actualizado {actualizado}",
                "muted")
        meter(cabecera, izquierda, True)

        derecha = caja(False, 8)
        derecha.set_valign(Gtk.Align.CENTER)
        opciones = ["Recientes", "A–Z", "Mejor valoradas", "Catálogo"]
        from componentes import combo
        combo(derecha, opciones, filtro["order"],
              lambda indice: self._set_filtro(tab, "order", indice), ancho=170)
        boton_icono(derecha, "view-refresh-symbolic", self._recargar_catalogo,
                    "Actualizar catálogo")
        meter(cabecera, derecha)
        meter(pagina, cabecera)

        self._fila_chips(pagina, tab, filtro)

        contador = etiqueta(pagina, "", "dim")
        es_live = TABS[tab][0] == "live"
        flow = (rejilla(3, 5, 12, 12) if es_live else rejilla(4, 7))
        meter(pagina, flow)

        vacio = caja(True, 0)
        vacio.set_no_show_all(True)
        meter(pagina, vacio)

        navegacion = caja(False, 8)
        navegacion.set_halign(Gtk.Align.CENTER)
        anterior = boton(navegacion, "‹  Anterior",
                         lambda: self._cambiar_pagina(tab, -1), "secondary")
        pagina_txt = etiqueta(navegacion, "", "dim")
        siguiente = boton(navegacion, "Siguiente  ›",
                          lambda: self._cambiar_pagina(tab, 1), "secondary")
        meter(pagina, navegacion)

        self._grid_ctx = {
            "tab": tab, "flow": flow, "contador": contador, "vacio": vacio,
            "anterior": anterior, "siguiente": siguiente, "pagina": pagina_txt,
        }
        self._render_grid(tab)

    def _fila_chips(self, pagina, tab, filtro):
        scroll = Gtk.ScrolledWindow()
        scroll.set_policy(Gtk.PolicyType.AUTOMATIC, Gtk.PolicyType.NEVER)
        scroll.set_overlay_scrolling(True)
        scroll.set_size_request(-1, 42)
        fila = caja(False, 7)
        scroll.add(fila)

        def chip(texto, valor, activo):
            clase = "chip active" if activo else "chip"
            return boton(fila, texto, lambda: self._set_filtro(tab, "cat", valor), clase,
                         recortar=False)

        chip("Todas", "all", filtro["cat"] == "all")
        chip("Mi lista", "fav", filtro["cat"] == "fav")
        categorias = self._top_categorias(tab)
        for nombre, cid in categorias:
            chip(nombre, cid, filtro["cat"] == cid)
        todas = self.groups.get(TABS[tab][0], {})
        restantes = [(limpiar_categoria(nombre), cid) for cid, nombre in todas.items()
                     if cid not in {c[1] for c in categorias}]
        if restantes:
            activo_nombre = next((limpiar_categoria(n) for c, n in todas.items()
                                  if c == filtro["cat"] and c not in {x[1] for x in categorias}),
                                 None)
            menu_opciones(fila, activo_nombre or "Más", sorted(restantes),
                          lambda valor: self._set_filtro(tab, "cat", valor),
                          clase="chip", icono_nombre="pan-down-symbolic",
                          activo=filtro["cat"])
        meter(pagina, scroll)

    def _top_categorias(self, tab):
        kind = TABS[tab][0]
        conteo = {}
        for row in self.rows.get(kind, []):
            cid = row.get("category_id")
            if cid is None:
                continue
            conteo[str(cid)] = conteo.get(str(cid), 0) + 1
        nombres = self.groups.get(kind, {})
        ordenadas = sorted(conteo.items(), key=lambda x: (-x[1], nombres.get(x[0], "")))
        return [(limpiar_categoria(nombres.get(cid, cid)), cid) for cid, _n in ordenadas[:7]]

    def _set_filtro(self, tab, campo, valor):
        filtro = self.filtros.setdefault(tab, {"cat": "all", "order": 0, "page": 0})
        filtro[campo] = valor
        filtro["page"] = 0
        self._animar_pagina = False  # cambiar un filtro no es cambiar de vista
        self.library(tab)

    def _cambiar_pagina(self, tab, delta):
        filtro = self.filtros.setdefault(tab, {"cat": "all", "order": 0, "page": 0})
        filtro["page"] = max(0, filtro["page"] + delta)
        self._render_grid(tab)

    def _filtrar(self, tab):
        kind = TABS[tab][0]
        filtro = self.filtros.setdefault(tab, {"cat": "all", "order": 0, "page": 0})
        categoria = filtro["cat"]
        filas = []
        for row in self.rows.get(kind, []):
            if categoria == "fav":
                if clave(kind, row) not in self.state["favoritos"]:
                    continue
            elif categoria != "all":
                ids = [str(row.get("category_id"))]
                ids += [str(x) for x in (row.get("category_ids") or [])]
                if str(categoria) not in ids:
                    continue
            filas.append((kind, row))
        orden = filtro["order"]
        if orden == 0:
            filas.sort(key=lambda x: orden_value(x[1]), reverse=True)
        elif orden == 1:
            filas.sort(key=lambda x: normalizar(x[1].get("name")))
        elif orden == 2:
            filas.sort(key=lambda x: rating(x[1]), reverse=True)
        return filas

    def _render_grid(self, tab):
        ctx = self._grid_ctx
        if not ctx or ctx.get("tab") != tab:
            return
        filtro = self.filtros.setdefault(tab, {"cat": "all", "order": 0, "page": 0})
        items = self._filtrar(tab)
        total_paginas = max(1, math.ceil(len(items) / PAGINA))
        filtro["page"] = max(0, min(filtro["page"], total_paginas - 1))
        pagina_actual = filtro["page"]
        inicio = pagina_actual * PAGINA

        for hijo in ctx["flow"].get_children():
            hijo.destroy()
        for hijo in ctx["vacio"].get_children():
            hijo.destroy()

        if items:
            ctx["flow"].show()
            ctx["vacio"].hide()
            for kind, row in items[inicio:inicio + PAGINA]:
                if kind == "live":
                    categoria = limpiar_categoria(self.groups.get("live", {}).get(
                        str(row.get("category_id")), "Canal en vivo"))
                    tarjeta = TarjetaLive(row, self._reproducir_live,
                                          con_epg=False, subtitulo=categoria)
                    ctx["flow"].add(tarjeta)
                else:
                    ctx["flow"].add(TarjetaPoster(kind, row, self._abrir_tarjeta))
            ctx["contador"].set_text(
                f"{len(items):,} resultados  ·  Página {pagina_actual + 1} de {total_paginas}")
        else:
            ctx["flow"].hide()
            ctx["vacio"].show()
            if filtro["cat"] == "fav":
                estado_vacio(ctx["vacio"], "starred-symbolic", "Tu lista está vacía",
                             "Añade películas o series con «Mi lista» y aparecerán aquí.",
                             "Ver todo el catálogo",
                             lambda: self._set_filtro(tab, "cat", "all"))
            else:
                estado_vacio(ctx["vacio"], "system-search-symbolic", "Sin resultados",
                             "No hay títulos en esta categoría. Prueba con otra o vuelve a todo el catálogo.",
                             "Ver todo el catálogo",
                             lambda: self._set_filtro(tab, "cat", "all"))
            ctx["contador"].set_text("0 resultados")
        ctx["anterior"].set_sensitive(pagina_actual > 0)
        ctx["siguiente"].set_sensitive(pagina_actual + 1 < total_paginas)
        ctx["pagina"].set_text(f"{pagina_actual + 1} / {total_paginas}")
        self.show_all()
        if self._scroll:
            self._scroll.get_vadjustment().set_value(0)

    def _abrir_tarjeta(self, kind, row):
        if kind == "live":
            self._envivo_ver(row)
        else:
            self.detail(kind, row)

    def _reproducir_live(self, _kind, row):
        self._envivo_ver(row)

    # ------------------------------------------------------------------ búsqueda
    def results(self, consulta):
        consulta = str(consulta or "").strip()
        if self.tab_actual == "Buscar":
            self._animar_pagina = False  # al teclear no se repite el fundido
        self.tab_actual = "Buscar"
        self._actualizar_nav("Buscar")
        pagina = self._pagina()
        etiqueta(pagina, f"Resultados para «{consulta}»", "title")
        if not consulta:
            self.show_all()
            return
        if self.catalogo_error:
            estado_error(pagina, "No pudimos buscar", self.catalogo_error,
                         reintentar=self._recargar_catalogo)
            self.show_all()
            return
        if not self.catalogo_cargado:
            etiqueta(pagina, "Buscando en todo el catálogo…", "muted")
            estado_cargando(pagina, "Preparando el catálogo…")
            self._asegurar_catalogo()
            self.show_all()
            return

        grupos = {kind: [r for r in rows if coincide(consulta, r.get("name"))]
                  for kind, rows in self.rows.items()}
        total = sum(len(v) for v in grupos.values())
        if total:
            etiqueta(pagina, f"{total:,} coincidencias en TV en vivo, películas y series", "muted")
        else:
            estado_vacio(
                pagina, "system-search-symbolic", "Sin resultados",
                f"No encontramos «{consulta}». Prueba con otro título o revisa la ortografía.",
                "Limpiar búsqueda", self._limpiar_busqueda, "edit-clear-symbolic",
            )
            self.show_all()
            return

        for kind, titulo, limite in (("movie", "Películas", 18),
                                     ("series", "Series", 18),
                                     ("live", "TV en vivo", 12)):
            filas = grupos.get(kind) or []
            if not filas:
                continue
            cabecera = caja(False, 10)
            etiqueta(cabecera, titulo, "section")
            etiqueta(cabecera, f"{len(filas):,}", "dim")
            meter(pagina, cabecera)
            if kind == "live":
                flow = rejilla(3, 4, 12, 12)
                for row in filas[:limite]:
                    tarjeta = TarjetaLive(row, self._reproducir_live)
                    flow.add(tarjeta)
                    self._cargar_epg(tarjeta)
            else:
                flow = rejilla(4, 7)
                for row in filas[:limite]:
                    flow.add(TarjetaPoster(kind, row, self._abrir_tarjeta))
            meter(pagina, flow)
            if len(filas) > limite:
                etiqueta(pagina, f"Mostrando {limite} de {len(filas):,}. Afina la búsqueda "
                                "con más palabras.", "tiny")
        self.show_all()

    # ------------------------------------------------------------------ utilidades
    def find(self, kind, nombre):
        objetivo = normalizar(nombre)
        return next((r for r in self.rows.get(kind, [])
                     if normalizar(r.get("name")) == objetivo), None)

    def _fila_por_clave(self, kind, row):
        if kind == "movie":
            ident = row.get("stream_id") or row.get("id")
            return next((r for r in self.rows.get("movie", [])
                         if str(r.get("stream_id")) == str(ident)), None)
        if kind == "series":
            ident = row.get("series_id") or row.get("id")
            return next((r for r in self.rows.get("series", [])
                         if str(r.get("series_id")) == str(ident)), None)
        if kind == "episode":
            return self._serie_de_fila(row)
        return None

    def _serie_de_fila(self, row):
        ident = row.get("series_id")
        if ident:
            serie = next((r for r in self.rows.get("series", [])
                          if str(r.get("series_id")) == str(ident)), None)
            if serie:
                return serie
        nombre = row.get("series_name")
        if nombre:
            return self.find("series", nombre)
        return None
