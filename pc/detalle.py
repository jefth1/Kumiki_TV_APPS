"""La ficha de una película o una serie: portada, acciones, créditos y capítulos."""
import os

import cairo
from gi.repository import Gdk, GLib, Gtk

import carteles
from armazon import MARGEN
from carteles import FONDO, REALCE, Cartel
from componentes import (Esqueleto, FilaEpisodio, TarjetaPoster, Tira, actualizar_boton, boton,
                         caja, clases, entera, estado_error, estado_vacio, etiqueta, icono,
                         meter, poner_clase, portada, progreso)
from medidas import e
from movimiento import animar, salida
from util import (anio_de, clave, duracion_desde_texto, duracion_legible, limpiar_categoria,
                  orden_value, rating, titulo_visible)

MORADO = (72 / 255, 50 / 255, 96 / 255)     # #483260
CAPITULOS_POR_VEZ = 12


class FondoFicha:
    """La imagen de la película a todo lo ancho, detrás de la barra. Sube con la página."""

    ALTO = 560

    def __init__(self, ventana, url):
        self.ventana = ventana
        self.pix = None
        self.sube = 0
        self._alfa = 1.0
        self._listas = {}
        en_marcha = []

        def listo(pix):
            if ventana.escenario.fondo not in (self, None) and en_marcha:
                return
            self.pix, self._listas = pix, {}
            if en_marcha:
                animar(ventana.escenario, 320, self._fundir)

        carteles.pedir(url, 1280, listo)
        en_marcha.append(True)

    def _fundir(self, t):
        self._alfa = salida(t)
        self.ventana.escenario.queue_draw()
        self.ventana.repintar_barra()

    def _componer(self, cr, w, h, con_foto):
        lista = cr.get_target().create_similar(cairo.Content.COLOR, w, h)
        c = cairo.Context(lista)
        c.set_source_rgb(*FONDO)
        c.paint()
        base = cairo.LinearGradient(0, 0, w * 0.8, h * 1.4)
        for punto, tono in ((0, REALCE), (0.45, MORADO), (1, FONDO)):
            base.add_color_stop_rgb(punto, *tono)
        c.set_source(base)
        c.paint()
        if con_foto:
            pw, ph = self.pix.get_width(), self.pix.get_height()
            k = max(w * 0.82 / pw, h / ph)      # a la derecha: el texto va a la izquierda
            c.save()
            c.translate(w - pw * k, (h - ph * k) * 0.2)
            c.scale(k, k)
            Gdk.cairo_set_source_pixbuf(c, self.pix, 0, 0)
            c.get_source().set_filter(cairo.FILTER_GOOD)
            c.paint()
            c.restore()
            lado = cairo.LinearGradient(0, 0, w, 0)
            for punto, alfa in ((0, 1), (0.18, 1), (0.5, 0.78), (0.95, 0.12)):
                lado.add_color_stop_rgba(punto, *FONDO, alfa)
            c.set_source(lado)
            c.paint()
        vertical = cairo.LinearGradient(0, 0, 0, h)
        for punto, alfa in ((0, 0.7), (0.25, 0.05), (0.5, 0.4), (1, 1)):
            vertical.add_color_stop_rgba(punto, *FONDO, alfa)
        c.set_source(vertical)
        c.paint()
        return lista

    def pintar(self, cr, w):
        h = e(self.ALTO)
        cr.save()
        cr.rectangle(0, 0, w, max(0, h - self.sube))
        cr.clip()
        capas = [(True, self._alfa)] if self.pix else []
        if not capas or self._alfa < 1:
            capas.insert(0, (False, 1))
        for con_foto, alfa in capas:
            llave = (w, h, con_foto)
            if llave not in self._listas:       # se arma una vez; al fundirse solo se encima
                self._listas = {k: v for k, v in self._listas.items() if k[:2] == (w, h)}
                self._listas[llave] = self._componer(cr, w, h, con_foto)
            cr.set_source_surface(self._listas[llave], 0, -self.sube)
            cr.paint_with_alpha(alfa)
        cr.restore()


def _numero(valor, respaldo=9999):
    return int(valor) if str(valor or "").isdigit() else respaldo


class DetalleMixin:
    def detail(self, kind, row, cartel=None):
        llave = clave(kind, row)
        if not self._detalle_actual:
            if not self._en_reproductor and self._cambio != "entrada":
                self._origen_ficha, self._fichas = self.tab_actual, []
        elif self._detalle_actual != llave:
            self._fichas.append(self._ficha)
        self._abrir_ficha(kind, row, cartel, "ficha")

    def _abrir_ficha(self, kind, row, cartel=None, cambio="volver"):
        if self._cambio == "vista":
            self._cambio, self._heroe = cambio, cartel
        self.tab_actual = "Series" if kind == "series" else "Películas"
        self._actualizar_nav(self.tab_actual)
        pagina = self._pagina(margen=0)
        pagina.set_spacing(e(24))
        self._detalle_actual, self._ficha = clave(kind, row), (kind, row)
        # Lo que ya se sabe de otra visita se muestra completo desde el principio.
        guardado = (self.series_cache if kind == "series" else self.movie_cache).get(
            str(row.get("series_id" if kind == "series" else "stream_id")))
        info = guardado.get("info") if isinstance(guardado, dict) else None
        info = info if isinstance(info, dict) else {}
        self.escenario.fondo = FondoFicha(self, self._imagen_de_fondo(info) or self._imagen_de_fondo(row))
        self._scroll.get_vadjustment().connect("value-changed", self._ficha_subida)

        volver = caja()
        volver.set_margin_start(e(MARGEN - 10))
        boton(volver, "Volver", self._cerrar_ficha, "volver", icono_nombre="volver")
        meter(pagina, volver)
        self._portada(pagina, kind, row, info)
        self._cuerpo = caja(True, 26)
        meter(pagina, self._cuerpo)
        if kind == "series":
            self._capitulos_de(row, guardado)
        else:
            self._similares(row)
            if not guardado:
                self._pedir_ficha(row)
        self.show_all()

    def _ficha_subida(self, adj):
        fondo = self.escenario.fondo
        if isinstance(fondo, FondoFicha):
            fondo.sube = round(adj.get_value())
            self.escenario.queue_draw()
            self.repintar_barra()

    def _cerrar_ficha(self):
        """Regresa a donde se abrió: otra ficha, la búsqueda o su sección."""
        self._cambio, self._heroe = "volver", self._cartel_ficha
        if self._fichas:
            self._abrir_ficha(*self._fichas.pop())
        elif self._origen_ficha == "Buscar":
            self._volver_a_resultados(self._consulta)
        else:
            self.go(self._origen_ficha or self.tab_actual)

    @staticmethod
    def _imagen_de_fondo(datos):
        fondo = datos.get("backdrop_path")
        fondo = fondo[0] if isinstance(fondo, list) and fondo else fondo
        return fondo if isinstance(fondo, str) and fondo.startswith("http") else None

    # ------------------------------------------------------------------ portada
    def _portada(self, pagina, kind, row, info):
        fila = caja(False, 32)
        fila.set_margin_start(e(MARGEN))
        fila.set_margin_end(e(MARGEN))
        self._cartel_ficha = Cartel(None, width=212, height=318, radius=14, max_px=440,
                                    simbolo="series" if kind == "series" else "cine", filete=True)
        self._cartel_ficha.cambiar(portada(row), titulo_visible(row))
        self._cartel_ficha.set_valign(Gtk.Align.START)
        meter(fila, self._cartel_ficha)

        textos = caja(True, 10)
        titulo = etiqueta(textos, titulo_visible(row), "titulo-ficha", wrap=True, lineas=2)
        titulo.set_max_width_chars(34)
        self._f_datos = etiqueta(textos, "", "cuerpo")
        fila_nota = caja(False, 14)
        nota = rating(row)
        if nota:
            estrella = caja(False, 6)
            meter(estrella, clases(icono("estrella", 17), "warning-text"))
            entera(etiqueta(estrella, f"{nota:.1f}", "numero"))
            meter(fila_nota, estrella)
        self._f_genero = etiqueta(fila_nota, "", "muted")
        meter(textos, fila_nota)

        self._f_avance = caja(False, 14)
        self._f_avance.set_margin_top(e(6))
        self._f_barra = progreso(self._f_avance)
        self._f_barra.set_size_request(e(280), -1)
        self._f_restante = etiqueta(self._f_avance, "", "muted")
        self._f_avance.show_all()
        self._f_avance.set_no_show_all(True)
        self._f_avance.hide()
        meter(textos, self._f_avance)

        self._f_acciones = caja(False, 10)
        self._f_acciones.set_margin_top(e(8))
        meter(textos, self._f_acciones)

        self._f_sinopsis = etiqueta(textos, "", "cuerpo", wrap=True, lineas=4)
        self._f_sinopsis.set_max_width_chars(84)
        self._f_sinopsis.set_margin_top(e(8))
        self._f_mas = boton(textos, "Leer más", self._leer_mas, "ghost leer-mas", recortar=False)
        self._f_mas.set_halign(Gtk.Align.START)
        self._f_mas.show_all()
        self._f_mas.set_no_show_all(True)
        self._f_mas.hide()
        self._f_sinopsis.connect("size-allocate", lambda *_: GLib.idle_add(self._revisar_sinopsis))
        self._f_creditos = Gtk.Grid(row_spacing=e(8), column_spacing=e(24))
        self._f_creditos.set_margin_top(e(4))
        meter(textos, self._f_creditos)
        meter(fila, textos, True)
        meter(pagina, fila)

        if kind == "movie":
            self._acciones_pelicula(row)
        self._poner_info(kind, row, info)

    def _poner_info(self, kind, row, info):
        """Completa la ficha con lo que sepa el proveedor."""
        try:
            segundos = int(float(info.get("duration_secs") or 0))
        except (TypeError, ValueError):
            segundos = 0
        estreno = str(info.get("releasedate") or info.get("releaseDate") or row.get("releaseDate")
                      or row.get("release_date") or "")[:4]
        datos = ["Serie" if kind == "series" else "Película",
                 anio_de(row) or (estreno if estreno.isdigit() else ""),
                 duracion_legible(segundos or duracion_desde_texto(info.get("duration")))
                 if kind == "movie" else "",
                 str(info.get("mpaa_rating") or info.get("age") or "").strip()]
        self._f_datos.set_text("  ·  ".join(d for d in datos if d))
        genero = str(info.get("genre") or row.get("genre") or "").strip()
        if not genero:
            tipo = "series" if kind == "series" else "movie"
            genero = limpiar_categoria(self.groups.get(tipo, {}).get(str(row.get("category_id")), ""))
        self._f_genero.set_text(genero)
        sinopsis = " ".join(str(info.get("plot") or info.get("description") or row.get("plot")
                                or "").split())
        self._f_sinopsis.set_text(sinopsis)
        self._f_sinopsis.set_visible(bool(sinopsis))
        self._f_sinopsis.set_no_show_all(not sinopsis)
        for hijo in self._f_creditos.get_children():
            hijo.destroy()
        creditos = (("Dirección", info.get("director") or row.get("director")),
                    ("Reparto", info.get("cast") or info.get("actors") or row.get("cast")),
                    ("País", info.get("country")))
        for i, (nombre, dato) in enumerate((n, " ".join(str(d).split())) for n, d in creditos if d):
            if dato:
                izquierda = entera(etiqueta(None, nombre, "muted"))
                izquierda.set_yalign(0)
                self._f_creditos.attach(izquierda, 0, i, 1, 1)
                texto = etiqueta(None, dato, None, wrap=True, lineas=2)
                texto.set_max_width_chars(78)
                self._f_creditos.attach(texto, 1, i, 1, 1)
        self._f_creditos.show_all()
        trailer = str(info.get("youtube_trailer") or row.get("youtube_trailer") or "").strip()
        self._f_trailer = trailer
        if kind == "movie":
            self._acciones_pelicula(row)

    def _leer_mas(self):
        abierta = self._f_sinopsis.get_lines() < 0
        self._f_sinopsis.set_lines(4 if abierta else -1)
        self._f_sinopsis.set_ellipsize(3 if abierta else 0)
        actualizar_boton(self._f_mas, "Leer más" if abierta else "Leer menos")

    def _revisar_sinopsis(self):
        """«Leer más» solo aparece si de verdad falta texto."""
        if self._detalle_actual and self._f_sinopsis.get_parent() is not None:
            abierta = self._f_sinopsis.get_lines() < 0
            hace_falta = abierta or self._f_sinopsis.get_layout().is_ellipsized()
            if self._f_mas.get_visible() != hace_falta:
                self._f_mas.set_visible(hace_falta)
        return False

    # ------------------------------------------------------------------ acciones
    def _rehacer_acciones(self):
        foco = self.get_focus()
        tenia = foco is not None and foco.is_ancestor(self._f_acciones)
        for hijo in self._f_acciones.get_children():
            hijo.destroy()
        return tenia

    def _mostrar_acciones(self, tenia_foco):
        self._f_acciones.show_all()
        if tenia_foco:
            self._f_acciones.get_children()[0].grab_focus()

    def _poner_avance(self, segundos, duracion):
        hay = segundos > 20 and duracion > segundos
        if hay:
            self._f_barra.set_fraction(segundos / duracion)
            self._f_restante.set_text(f"Quedan {duracion_legible(duracion - segundos)}")
        self._f_avance.set_visible(hay)

    def _acciones_pelicula(self, row):
        tenia = self._rehacer_acciones()
        avance = self.state["progreso"].get(clave("movie", row)) or {}
        a_medias = avance.get("seconds", 0) > 20
        self._poner_avance(avance.get("seconds", 0), avance.get("duration") or 0)

        def ver(desde_el_principio=False):
            self._reproducir("movie", row, resume=not desde_el_principio,
                             start=0 if desde_el_principio else None,
                             volver=lambda: self.detail("movie", row))

        boton(self._f_acciones, "Continuar" if a_medias else "Ver película", ver, "primary grande",
              icono_nombre="play", recortar=False)
        if a_medias:
            boton(self._f_acciones, "Ver desde el principio", lambda: ver(True), "tonal",
                  icono_nombre="reiniciar", recortar=False)
        self._acciones_comunes("movie", row)
        self._mostrar_acciones(tenia)

    def _acciones_comunes(self, kind, row):
        trailer = getattr(self, "_f_trailer", "")
        if trailer:
            boton(self._f_acciones, "Ver tráiler", lambda: self._abrir_trailer(trailer), "tonal",
                  icono_nombre="cine", recortar=False)
        llave, favoritos = clave(kind, row), self.state["favoritos"]
        widget = boton(self._f_acciones, "Mi lista", None, "tonal", icono_nombre="agregar",
                       recortar=False)

        def pintar():
            guardado = llave in favoritos
            actualizar_boton(widget, "En Mi lista" if guardado else "Mi lista",
                             "listo" if guardado else "agregar")
            widget.set_tooltip_text("Quitar de Mi lista" if guardado else "Guardar en Mi lista")

        def alternar(_w):
            if llave in favoritos:
                favoritos.remove(llave)
                self._notificar("Quitado de Mi lista")
            else:
                favoritos.append(llave)
                self._notificar("Guardado en Mi lista", "check")
            pintar()
            self._guardar_estado()

        widget.connect("clicked", alternar)
        pintar()

    def _abrir_trailer(self, valor):
        uri = valor if valor.startswith("http") else "https://www.youtube.com/watch?v=" + valor
        if os.name == "nt":
            os.startfile(uri)
        else:
            Gtk.show_uri_on_window(self, uri, Gdk.CURRENT_TIME)

    # ------------------------------------------------------------------ película
    def _pedir_ficha(self, row):
        api, ident = self.api, row.get("stream_id")

        def listo(datos):
            info = datos.get("info") if isinstance(datos, dict) else None
            if not isinstance(info, dict):
                return
            self.movie_cache[str(ident)] = datos
            self._poner_info("movie", row, info)
            self._fondo_nuevo(info)

        self._hilo(lambda: api.pedir("get_vod_info", vod_id=ident), listo, lambda _m: None)

    def _fondo_nuevo(self, info):
        url = self._imagen_de_fondo(info)
        actual = self.escenario.fondo
        if url and isinstance(actual, FondoFicha) and actual.pix is None:
            self.escenario.fondo = nuevo = FondoFicha(self, url)
            nuevo.sube = actual.sube

    def _similares(self, row):
        """Títulos de la misma categoría, los mejor calificados primero."""
        categoria = str(row.get("category_id") or "")
        actual, nombre = clave("movie", row), titulo_visible(row).casefold()
        candidatas = [r for r in self.catalogo.por_categoria["movie"].get(categoria, ())
                      if portada(r) and clave("movie", r) != actual
                      and titulo_visible(r).casefold() != nombre]
        if not candidatas:
            return
        candidatas.sort(key=lambda r: (rating(r), orden_value(r)), reverse=True)
        titulo = limpiar_categoria(self.groups.get("movie", {}).get(categoria, ""))
        tira = meter(self._cuerpo, Tira(f"Más en {titulo}" if titulo else "Más para ver", MARGEN,
                                        gap=4))
        tira.fila.set_margin_start(e(MARGEN - 7))
        tira.llenar(candidatas[:16], self._tarjeta("movie"))

    # ------------------------------------------------------------------ serie
    def _capitulos_de(self, row, guardado):
        self._serie_actual, self._serie_grupos = row, None
        self._serie_temporada, self._serie_episodios = None, []
        self._serie_zona = zona = caja(True, 14)
        zona.set_margin_start(e(MARGEN))
        zona.set_margin_end(e(MARGEN))
        meter(self._cuerpo, zona)
        if guardado:
            self._render_serie(row, guardado)
            return
        tenia = self._rehacer_acciones()
        espera = boton(self._f_acciones, "Cargando capítulos…", None, "primary grande",
                       icono_nombre="play", recortar=False)
        espera.set_sensitive(False)
        self._acciones_comunes("series", row)
        self._mostrar_acciones(tenia)
        meter(zona, Esqueleto(lambda w, _h: ((0, i * e(84), w, e(70), e(12)) for i in range(4)), e(330)))
        self._cargar_serie(row)

    def _cargar_serie(self, row):
        api, ident, zona = self.api, row.get("series_id"), self._serie_zona

        def listo(datos):
            if self._serie_zona is not zona:
                return
            if not isinstance(datos, dict):
                fallo("El proveedor envió una respuesta que no se entiende.")
                return
            self.series_cache[str(ident)] = datos
            info = datos.get("info")
            info = info if isinstance(info, dict) else {}
            self._poner_info("series", row, info)
            self._fondo_nuevo(info)
            self._render_serie(row, datos)

        def fallo(mensaje):
            if self._serie_zona is zona:
                for hijo in zona.get_children():
                    hijo.destroy()
                estado_error(zona, "No se pudieron cargar los capítulos", mensaje,
                             reintentar=lambda: self._reintentar_serie(row))
                zona.show_all()

        self._hilo(lambda: api.pedir("get_series_info", series_id=ident), listo, fallo)

    def _reintentar_serie(self, row):
        for hijo in self._serie_zona.get_children():
            hijo.destroy()
        etiqueta(self._serie_zona, "Cargando capítulos…", "muted")
        self._serie_zona.show_all()
        self._cargar_serie(row)

    @staticmethod
    def _agrupar(datos):
        """Temporada → capítulos en orden, sin los que no se pueden abrir."""
        grupos = datos.get("episodes") or {}
        if isinstance(grupos, list):
            grupos = {str(i + 1): g for i, g in enumerate(grupos)}
        limpios = {}
        for temporada in sorted(grupos, key=lambda t: (_numero(t), str(t))):
            episodios = grupos[temporada]
            validos = [x for x in episodios if isinstance(x, dict)
                       and (x.get("id") or x.get("stream_id"))] if isinstance(episodios, list) else []
            if validos:
                limpios[str(temporada)] = sorted(validos, key=lambda x: _numero(x.get("episode_num")))
        return limpios

    def _ultimo_visto(self, row):
        """(temporada, id) del último capítulo que se dejó a medias en esta serie."""
        mejor, hallado = -1, None
        for valor in self.state["progreso"].values():
            if not isinstance(valor, dict) or valor.get("kind") != "episode":
                continue
            fila = valor.get("row") or {}
            if (str(fila.get("series_id")) != str(row.get("series_id"))
                    and str(fila.get("series_name")) != str(row.get("name"))):
                continue
            if int(valor.get("updated") or 0) > mejor:
                mejor = int(valor.get("updated") or 0)
                hallado = (str(fila.get("season") or ""), str(fila.get("id") or fila.get("stream_id")))
        return hallado

    def _render_serie(self, row, datos):
        zona = self._serie_zona
        for hijo in zona.get_children():
            hijo.destroy()
        self._serie_grupos = grupos = self._agrupar(datos)
        if not grupos:
            self._rehacer_acciones()
            self._acciones_comunes("series", row)
            self._mostrar_acciones(False)
            estado_vacio(zona, "series", "Todavía no hay capítulos",
                         "Esta serie aún no tiene capítulos disponibles.")
            zona.show_all()
            return
        cabecera = caja(False, 14)
        etiqueta(cabecera, "Capítulos", "seccion")
        self._serie_cuantos = etiqueta(cabecera, "", "muted")
        self._serie_cuantos.set_yalign(0.75)
        meter(zona, cabecera)
        temporadas = Gtk.FlowBox()
        temporadas.set_selection_mode(Gtk.SelectionMode.NONE)
        temporadas.set_max_children_per_line(40)
        temporadas.set_column_spacing(e(8))
        temporadas.set_row_spacing(e(8))
        self._serie_botones = {}
        if len(grupos) > 1:
            for numero in grupos:
                nombre = ("Especiales" if numero == "0" else f"Temporada {numero}"
                          if len(grupos) <= 8 else f"T{numero}")
                b = boton(None, nombre, lambda t=numero: self._ver_temporada(t), "temporada",
                          recortar=False)
                celda = Gtk.FlowBoxChild()
                celda.set_can_focus(False)
                celda.set_halign(Gtk.Align.START)
                celda.add(b)
                temporadas.add(celda)
                self._serie_botones[numero] = b
            meter(zona, temporadas)
        self._serie_lista = caja(True, 2)
        meter(zona, self._serie_lista)
        visto = self._ultimo_visto(row)
        self._ver_temporada(visto[0] if visto and visto[0] in grupos else
                            next((t for t in grupos if t != "0"), "0"))

    def _ver_temporada(self, temporada):
        row, episodios = self._serie_actual, self._serie_grupos[temporada]
        self._serie_temporada, self._serie_episodios = temporada, episodios
        n = len(episodios)
        self._serie_cuantos.set_text(f"{n} capítulo{'' if n == 1 else 's'}")
        for numero, b in self._serie_botones.items():
            poner_clase(b, "active", numero == temporada)
        for hijo in self._serie_lista.get_children():
            hijo.destroy()
        visto = self._ultimo_visto(row)
        toca = next((x for x in episodios
                     if visto and str(x.get("id") or x.get("stream_id")) == visto[1]), None)
        empezada, toca = toca is not None, toca or episodios[0]
        self._acciones_serie(row, toca, temporada, empezada)
        con_imagen = sum(isinstance(x.get("info"), dict) and bool(x["info"].get("movie_image"))
                         for x in episodios) > n / 2
        lista, ticket = self._serie_lista, self.ticket

        def agregar(desde):
            if ticket != self.ticket or temporada != self._serie_temporada:
                return False
            for x in episodios[desde:desde + CAPITULOS_POR_VEZ]:
                avance = self.state["progreso"].get(clave("episode", self._ep_a_fila(x, row, temporada)))
                fila = meter(lista, FilaEpisodio(x, row, self._reproducir_episodio, avance,
                                                 con_imagen, toca=x is toca))
                fila.show_all()
            if desde + CAPITULOS_POR_VEZ < n:
                # Las temporadas largas se arman por partes para no trabar la pantalla.
                GLib.idle_add(agregar, desde + CAPITULOS_POR_VEZ)
            return False

        agregar(0)
        self._serie_zona.show_all()

    def _acciones_serie(self, row, episodio, temporada, empezada):
        tenia = self._rehacer_acciones()
        fila = self._ep_a_fila(episodio, row, temporada)
        avance = self.state["progreso"].get(clave("episode", fila)) or {}
        self._poner_avance(avance.get("seconds", 0), avance.get("duration") or 0)
        verbo = "Continuar" if empezada else "Ver"
        boton(self._f_acciones, f"{verbo} T{temporada} E{fila.get('episode_num') or 1}",
              lambda: self._reproducir_episodio(episodio), "primary grande", icono_nombre="play",
              recortar=False)
        if empezada:
            boton(self._f_acciones, "Ver desde el principio",
                  lambda: self._reproducir_episodio(episodio, desde_el_principio=True), "tonal",
                  icono_nombre="reiniciar", recortar=False)
        self._acciones_comunes("series", row)
        self._mostrar_acciones(tenia)

    def _reproducir_episodio(self, episodio, desde_el_principio=False):
        row = self._serie_actual
        fila = self._ep_a_fila(episodio, row, self._serie_temporada)
        self._reproducir("episode", fila, resume=not desde_el_principio,
                         start=0 if desde_el_principio else None,
                         volver=lambda: self.detail("series", row), serie=row,
                         temporada=self._serie_temporada, episodios=self._serie_episodios)

    @staticmethod
    def _ep_a_fila(episodio, serie, temporada):
        return dict(
            episodio,
            name=episodio.get("title") or serie.get("name") or "Capítulo",
            series_name=serie.get("name"),
            series_id=serie.get("series_id"),
            cover=serie.get("cover"),
            season=episodio.get("season") or temporada,
            episode_num=episodio.get("episode_num"),
        )
