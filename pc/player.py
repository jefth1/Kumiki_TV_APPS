"""Reproductor integrado: mpv incrustado y controles GTK propios."""
import os
import time

from gi.repository import Gtk, Gdk, GLib

from comun import APP
from mpv import MpvPlayer, MpvError
from util import (clave, fila_segura, formatear_tiempo, limpiar_titulo_episodio, normalizar,
                  titulo_visible, anio_de)
from componentes import (actualizar_boton, angosta, boton, boton_icono, caja, clases, entera,
                         etiqueta, meter)
from medidas import e
from zapping import ZappingMixin

# Los idiomas que declaran los videos, en palabras. Las claves son códigos ISO 639.
IDIOMAS = {"es": "Español", "spa": "Español", "esp": "Español", "en": "Inglés", "eng": "Inglés",
           "fr": "Francés", "fre": "Francés", "fra": "Francés", "pt": "Portugués",
           "por": "Portugués", "it": "Italiano", "ita": "Italiano", "de": "Alemán",
           "ger": "Alemán", "deu": "Alemán", "ja": "Japonés", "jpn": "Japonés", "ko": "Coreano",
           "kor": "Coreano", "zh": "Chino", "chi": "Chino", "zho": "Chino", "ru": "Ruso",
           "rus": "Ruso", "ar": "Árabe", "ara": "Árabe", "hi": "Hindi", "hin": "Hindi",
           "tr": "Turco", "tur": "Turco", "pl": "Polaco", "pol": "Polaco", "nl": "Neerlandés",
           "dut": "Neerlandés", "nld": "Neerlandés", "sv": "Sueco", "swe": "Sueco",
           "ca": "Catalán", "cat": "Catalán"}
REGIONES = {"mx": "latino", "419": "latino", "la": "latino", "es": "de España",
            "us": "de Estados Unidos", "gb": "británico", "br": "de Brasil", "pt": "de Portugal"}
CANALES = {1: "mono", 2: "estéreo", 6: "5.1", 8: "7.1"}


def nombres_de_pistas(pistas):
    """(nombre, id) de cada pista, en palabras y sin dos iguales."""
    halladas = []
    for pista in pistas:
        partes = str(pista.get("lang") or "").lower().replace("_", "-").split("-")
        idioma = IDIOMAS.get(partes[0], "")
        if idioma and len(partes) > 1 and partes[-1] in REGIONES:
            idioma = f"{idioma} {REGIONES[partes[-1]]}"
        titulo = " ".join(str(pista.get("title") or "").split())
        if idioma and titulo and normalizar(idioma.split()[0]) not in normalizar(titulo):
            nombre = f"{idioma}  ·  {titulo}"
        else:
            nombre = titulo or idioma or f"Pista {pista.get('id')}"
        if pista.get("forced") and "forz" not in normalizar(nombre) and "forced" not in normalizar(nombre):
            nombre += "  ·  solo lo que no está en tu idioma"
        halladas.append([nombre, pista])
    for i, (nombre, pista) in enumerate(halladas):
        if sum(n == nombre for n, _ in halladas) > 1:
            # Dos «Español»: las distingue el sonido o, si es igual, su número.
            sonido = CANALES.get(pista.get("demux-channel-count") or pista.get("audio-channels"))
            iguales = [q for n, q in halladas if n == nombre]
            canales = {q.get("demux-channel-count") or q.get("audio-channels") for q in iguales}
            halladas[i].append(sonido if sonido and len(canales) == len(iguales)
                               else str(iguales.index(pista) + 1))
    return [(f"{h[0]}  ·  {h[2]}" if len(h) > 2 else h[0], h[1].get("id")) for h in halladas]


class PlayerMixin(ZappingMixin):
    # ------------------------------------------------------------------ arranque
    def _reproducir(self, kind, row, resume=True, start=None, volver=None,
                    serie=None, temporada=None, episodios=None):
        if not self.api:
            self.account()
            return
        try:
            url = self._url_reproduccion(kind, row)
        except ValueError as error:
            self._notificar(str(error), "error")
            return

        if self._en_reproductor:
            self._detener_reproductor(guardar=True)

        posicion = 0
        if start is not None:
            posicion = max(0, int(start))
        elif resume and kind != "live":
            guardado = self.state["progreso"].get(clave(kind, row)) or {}
            try:
                posicion = int(guardado.get("seconds") or 0)
            except (TypeError, ValueError):
                posicion = 0
            if posicion < 15:
                posicion = 0

        if kind == "live":
            self._recordar_canal(row)
        self._zap_reiniciar()
        self._volumen_guardar_id = None
        self._player_ctx = {
            "kind": kind, "row": row, "volver": volver, "serie": serie,
            "temporada": temporada, "episodios": episodios or [],
        }
        self._siguiente = self._siguiente_episodio(kind, row, episodios, temporada) \
            if kind == "episode" else None
        self._anotar_lugar()
        self._en_reproductor = True
        self._pausado = False
        self._arrastrando = False
        self._fin_pendiente = False
        self._error_visible = False
        self._ultimo_guardado = 0
        self._player_titulo = self._titulo_reproductor(kind, row, serie)
        self._player_sub = self._subtitulo_reproductor(kind, row, serie, temporada)

        try:
            self.set_decorated(False)
            self.set_title(self._player_titulo)
        except Exception:  # noqa: BLE001
            pass
        self._ubicar_header()
        self._construir_reproductor(kind, row, serie, temporada)
        self.show_all()
        self._fin_panel.hide()
        self._siguiente_panel.hide()
        self._controles_visibles = True
        self._sobre_controles = False
        self._ultimo_puntero = None
        self._ultima_actividad = time.monotonic()
        self._actualizar_boton_pantalla()
        self.present()
        self._player_url = url
        self._player_inicio = posicion
        GLib.idle_add(self._arrancar_mpv, url, posicion)

    def _arrancar_mpv(self, url, posicion):
        if not self._en_reproductor:
            return False
        kind = self._player_ctx["kind"]
        live = kind == "live"
        xid = self._xid_actual()
        self._wid_mpv = xid
        self._video_incrustado = xid is not None
        try:
            self.player = MpvPlayer(wid=xid, volume=self.state.get("volumen", 100))
            self.player.start(url, start=posicion, live=live, title=self._player_titulo,
                              audio=self.state.get("idioma_audio"),
                              subs=self.state.get("idioma_sub"))
        except MpvError as error:
            self.player = None
            self._mostrar_error_player(str(error))
            return False
        self._player_sub_widget.set_text("Cargando…")
        self._pausado = False
        self._actualizar_boton_pausa()
        if not live:
            self._seek.set_sensitive(True)
        self.present()
        self._tick_id = GLib.timeout_add(500, self._tick)
        if live:
            GLib.timeout_add(700, self._zap_placa)
        return False

    def _xid_actual(self):
        """Ventana nativa (XID o HWND) donde se incrusta mpv, si existe."""
        try:
            self._video.realize()
            ventana = self._video.get_window()
            if ventana is not None and os.name == "nt":
                import sistema_windows
                return sistema_windows.hwnd(ventana)
            if ventana is not None and hasattr(ventana, "get_xid"):
                xid = ventana.get_xid()
                return xid or None
        except Exception:  # noqa: BLE001
            pass
        return None

    def _url_reproduccion(self, kind, row):
        if kind == "live":
            formatos = self.info.get("allowed_output_formats") or []
            ext = "m3u8" if "m3u8" in formatos else "ts"
            return self.api.direccion("live", row.get("stream_id"), ext)
        if kind == "movie":
            ext = row.get("container_extension") or "mp4"
            return self.api.direccion("movie", row.get("stream_id"), ext)
        ext = row.get("container_extension") or "mp4"
        ident = row.get("id") or row.get("stream_id")
        return self.api.direccion("series", ident, ext)

    # ------------------------------------------------------------------ interfaz
    def _construir_reproductor(self, kind, row, serie, temporada):
        self.escenario.preparar(None)
        self.telon_abierto()
        self._cambio = "vista"
        self.escenario.fondo = None
        self.banda.hide()
        for hijo in self.content.get_children():
            hijo.destroy()
        self._rejilla = self._riel = self._scroll = None
        en_vivo = kind == "live"
        raiz = caja(True, 0, "player-root")
        self.content.pack_start(raiz, True, True, 0)

        # Barra de arriba --------------------------------------------------
        self._barra_superior = caja(False, 14, "player-top")
        boton_icono(self._barra_superior, "volver", self._salir_reproductor, "Volver (Esc)",
                    "icon", 22)
        titulos = caja(True, 1)
        titulos.set_valign(Gtk.Align.CENTER)
        self._player_titulo_widget = angosta(etiqueta(titulos, self._player_titulo, "player-title"))
        self._player_sub_widget = angosta(etiqueta(titulos, self._player_sub, "player-sub"))
        meter(self._barra_superior, titulos, True)
        self._reloj = None
        if en_vivo:
            vivo = caja(False, 8)
            vivo.set_valign(Gtk.Align.CENTER)
            punto = clases(caja(), "punto")
            punto.set_valign(Gtk.Align.CENTER)
            meter(vivo, punto)
            entera(etiqueta(vivo, "En vivo", "en-vivo"))
            meter(self._barra_superior, vivo)
        meter(raiz, self._barra_superior)

        # Zona de video ----------------------------------------------------
        self._zona_video = Gtk.Overlay()
        self._video = clases(Gtk.DrawingArea(), "player-video")
        self._video.set_hexpand(True)
        self._video.set_vexpand(True)
        # mpv no captura el ratón: el movimiento y los clics sobre el video
        # llegan aquí (y suben a la ventana) para mostrar los controles.
        self._video.add_events(Gdk.EventMask.POINTER_MOTION_MASK
                               | Gdk.EventMask.BUTTON_PRESS_MASK
                               | Gdk.EventMask.SCROLL_MASK
                               | Gdk.EventMask.SMOOTH_SCROLL_MASK)
        self._video.connect("button-press-event", self._clic_video)
        self._video.connect("scroll-event", self._rueda_video)
        self._zona_video.add(self._video)
        self._fin_panel = self._construir_fin()
        self._zona_video.add_overlay(self._fin_panel)
        meter(raiz, self._zona_video, True)

        # Siguiente capítulo -----------------------------------------------
        if self._siguiente:
            self._siguiente_panel = self._construir_siguiente()
            meter(raiz, self._siguiente_panel)
        else:
            self._siguiente_panel = caja(True, 0)

        # Controles --------------------------------------------------------
        self._barra_inferior = barra = caja(True, 6, "player-bottom")
        meter(raiz, barra)
        self._seek = Gtk.Scale.new_with_range(Gtk.Orientation.HORIZONTAL, 0, 1000, 1)
        self._seek.set_draw_value(False)
        self._seek.set_can_focus(False)
        self._seek.set_sensitive(False)
        self._seek.connect("change-value", self._seek_cambiado)
        self._seek.connect("button-press-event", self._seek_pulsado)
        self._seek.connect("button-release-event", self._seek_soltado)
        self._tiempo = self._duracion = None
        if not en_vivo:
            fila = caja(False, 14)
            self._tiempo = entera(etiqueta(fila, "0:00", "player-time"))
            meter(fila, self._seek, True)
            self._duracion = entera(etiqueta(fila, "", "player-time", xalign=1))
            meter(barra, fila)

        controles = caja(False, 6)
        self._btn_pausa = boton_icono(controles, "pausa", self._alternar_pausa,
                                      "Pausar (Espacio)", "pausa", 22)
        self._btn_pausa.set_margin_end(e(8))
        if not en_vivo:
            boton_icono(controles, "atras10", lambda: self._saltar(-10), "Regresar 10 segundos (←)",
                        tam=26)
            boton_icono(controles, "adelante10", lambda: self._saltar(10),
                        "Adelantar 10 segundos (→)", tam=26)
        if self._siguiente:
            boton_icono(controles, "siguiente", self._siguiente_episodio_ahora,
                        "Siguiente capítulo (N)", tam=22)
        self._volumen_btn = boton_icono(controles, "volumen", self._alternar_silencio,
                                        "Silenciar (M)", tam=22)
        self._volumen = Gtk.Scale.new_with_range(Gtk.Orientation.HORIZONTAL, 0, 130, 1)
        self._volumen.set_draw_value(False)
        self._volumen.set_can_focus(False)
        clases(self._volumen, "volume")
        self._volumen.set_size_request(e(120), -1)
        self._volumen.set_value(self.state.get("volumen", 100))
        self._volumen.connect("change-value", self._volumen_cambiado)
        self._volumen.connect("button-release-event", self._volumen_soltado)
        self._volumen.set_tooltip_text("Volumen (+ y −)")
        meter(controles, self._volumen)
        meter(controles, caja(), True)

        self._menu_abierto = None
        self._audio_btn = boton(controles, "Audio", lambda: self._menu_pistas("audio"), "pista",
                                icono_nombre="audio", tooltip="Cambiar el audio (A)", recortar=False)
        self._sub_btn = boton(controles, "Subtítulos", lambda: self._menu_pistas("sub"), "pista",
                              icono_nombre="subtitulos", tooltip="Cambiar los subtítulos (S)",
                              recortar=False)
        self._btn_pantalla = boton_icono(controles, "completa", self._alternar_pantalla,
                                         "Pantalla completa (F)", tam=21)
        for widget in (self._audio_btn, self._sub_btn):
            widget.set_valign(Gtk.Align.CENTER)
        self._sub_btn.set_margin_end(e(4))
        meter(barra, controles)

        self._actualizar_boton_pausa()
        self._actualizar_icono_volumen()

    def _construir_fin(self):
        panel = clases(caja(True, 12), "player-end")
        panel.set_halign(Gtk.Align.CENTER)
        panel.set_valign(Gtk.Align.CENTER)
        self._fin_titulo = etiqueta(panel, "", "seccion", xalign=0.5)
        self._fin_texto = etiqueta(panel, "", "muted", xalign=0.5, wrap=True, max_chars=48)
        self._fin_texto.set_justify(Gtk.Justification.CENTER)
        fila = caja(False, 10)
        fila.set_halign(Gtk.Align.CENTER)
        fila.set_margin_top(e(8))
        self._fin_repetir = boton(fila, "Ver otra vez", self._repetir, "primary",
                                  icono_nombre="reiniciar", recortar=False)
        if self._siguiente:
            boton(fila, "Siguiente capítulo", self._siguiente_episodio_ahora, "tonal",
                  icono_nombre="siguiente", recortar=False)
        boton(fila, "Volver", self._salir_reproductor, "tonal", recortar=False)
        meter(panel, fila)
        return panel

    def _construir_siguiente(self):
        panel = caja(False, 16, "next-up")
        texto = caja(True, 2)
        etiqueta(texto, "Sigue", "dim")
        serie = self._player_ctx.get("serie") or {}
        nombre = limpiar_titulo_episodio(self._siguiente.get("name"), serie.get("name") or "")
        etiqueta(texto, f"T{self._siguiente.get('season') or '?'} "
                        f"E{self._siguiente.get('episode_num') or '?'}  ·  {nombre}", "nombre")
        meter(panel, texto, True)
        b = boton(panel, "Ver ahora", self._siguiente_episodio_ahora, "primary",
                  icono_nombre="play", recortar=False)
        b.set_valign(Gtk.Align.CENTER)
        return panel

    # ------------------------------------------------------------------ controles
    def _seek_cambiado(self, _scale, _scroll, valor):
        if not self.player or self._player_ctx["kind"] == "live":
            return False
        self.player.command("seek", max(0.0, min(100.0, valor / 10.0)),
                            "absolute-percent")
        return False

    def _seek_pulsado(self, *_):
        self._arrastrando = True
        return False

    def _seek_soltado(self, *_):
        self._arrastrando = False
        return False

    def _volumen_cambiado(self, _scale, _scroll, valor):
        volumen = int(max(0, min(130, valor)))
        self.state["volumen"] = volumen
        if self.player:
            self.player.command("set_property", "volume", volumen)
        self._actualizar_icono_volumen()
        return False

    def _volumen_soltado(self, *_):
        self._volumen_guardar_id = None
        self._guardar_estado()
        return False

    def _alternar_silencio(self):
        if self.player:
            self.player.command("set_property", "mute", not self.player.get("mute"))
            self._actualizar_icono_volumen()

    def _alternar_pausa(self):
        if not self.player:
            return
        self._pausado = not self._pausado
        self.player.command("set_property", "pause", self._pausado)
        self._actualizar_boton_pausa()
        self._actividad_reproductor()

    def _actualizar_boton_pausa(self):
        self._btn_pausa.get_child().poner("play" if self._pausado else "pausa")
        self._btn_pausa.set_tooltip_text("Continuar (Espacio)" if self._pausado else "Pausar (Espacio)")

    def _actualizar_icono_volumen(self):
        valor = self._volumen.get_value()
        mudo = valor <= 0 or bool(self.player and self.player.get("mute"))
        self._volumen_btn.get_child().poner("mudo" if mudo else
                                            "volumen_bajo" if valor < 50 else "volumen")
        self._volumen_btn.set_tooltip_text("Activar el sonido (M)" if mudo else "Silenciar (M)")

    def _saltar(self, segundos):
        if not self.player or self._player_ctx["kind"] == "live":
            return
        self.player.seek(segundos, "relative")

    def _menu_pistas(self, tipo):
        """Lista de audios o subtítulos. Es un menú con ventana propia: así siempre
        queda encima del video, que ocupa su propia ventana."""
        pistas = [p for p in self.player.tracks() if p.get("type") == tipo] if self.player else []
        actual = next((p.get("id") for p in pistas if p.get("selected")), "no")
        opciones = nombres_de_pistas(pistas)
        if tipo == "sub" and opciones:
            opciones.insert(0, ("Sin subtítulos", "no"))
        menu = Gtk.Menu()
        menu.attach_to_widget(self._audio_btn if tipo == "audio" else self._sub_btn, None)
        grupo = None
        for texto, ident in opciones:
            item = Gtk.RadioMenuItem.new_with_label_from_widget(grupo, texto)
            grupo = grupo or item
            item.set_active(ident == actual)
            item.connect("activate", self._elegir_pista, tipo, ident, texto)
            menu.append(item)
        if not opciones:
            item = Gtk.MenuItem(label="Este video no trae subtítulos" if tipo == "sub"
                                else "Este video tiene un solo audio")
            item.set_sensitive(False)
            menu.append(item)
        menu.show_all()
        menu.connect("deactivate", self._menu_cerrado)
        self._menu_abierto = menu
        menu.popup_at_widget(self._audio_btn if tipo == "audio" else self._sub_btn,
                             Gdk.Gravity.NORTH_EAST, Gdk.Gravity.SOUTH_EAST, None)

    def _menu_cerrado(self, _menu):
        self._menu_abierto = None
        self._actividad_reproductor()

    def _elegir_pista(self, item, tipo, ident, texto):
        if item.get_active() and self.player:
            self.player.command("set_property", "aid" if tipo == "audio" else "sid", ident)
            self._recordar_idioma(tipo, ident)

    # Lo que se elige en una película se respeta en la siguiente.
    def _recordar_idioma(self, tipo, ident):
        idioma = next((p.get("lang") for p in self.player.tracks()
                       if p.get("type") == tipo and p.get("id") == ident), None)
        if ident == "no" or idioma:
            self.state["idioma_audio" if tipo == "audio" else "idioma_sub"] = idioma or "no"
            self._guardar_estado()

    def _alternar_pantalla(self):
        if self._es_pantalla_completa():
            self.unfullscreen()
        else:
            self.fullscreen()
        self._actividad_reproductor()

    def _actualizar_boton_pantalla(self):
        if self._en_reproductor:
            llena = self._es_pantalla_completa()
            self._btn_pantalla.get_child().poner("reducir" if llena else "completa")
            self._btn_pantalla.set_tooltip_text("Salir de pantalla completa (F)" if llena
                                                else "Pantalla completa (F)")

    # ------------------------------------------------------------------ controles a la vista
    # Los controles se ocultan tras unos segundos sin actividad mientras se
    # reproduce, y reaparecen al mover el ratón, pulsar una tecla o pausar.
    OCULTAR_CONTROLES_TRAS = 3.0

    def _actividad_reproductor(self):
        self._ultima_actividad = time.monotonic()
        self._mostrar_controles()

    def _movimiento_reproductor(self, _widget, evento):
        if not self._en_reproductor:
            return False
        punto = (round(evento.x_root), round(evento.y_root))
        # Mostrar u ocultar barras redistribuye la ventana y puede generar
        # eventos de movimiento sin que el ratón se haya movido: se ignoran.
        if punto == self._ultimo_puntero:
            return False
        self._ultimo_puntero = punto
        self._sobre_controles = self._puntero_en_controles(*punto)
        self._actividad_reproductor()
        return False

    def _puntero_en_controles(self, x, y):
        for barra in (self._barra_superior, self._barra_inferior):
            if not barra.get_visible() or barra.get_window() is None:
                continue
            area = barra.get_allocation()
            ox, oy = barra.get_window().get_root_coords(area.x, area.y)
            if ox <= x < ox + area.width and oy <= y < oy + area.height:
                return True
        return False

    def _clic_video(self, _widget, evento):
        if evento.type == Gdk.EventType._2BUTTON_PRESS and evento.button == 1:
            self._alternar_pantalla()
        else:
            self._actividad_reproductor()
        return False

    def _rueda_video(self, _widget, evento):
        """La rueda del ratón sube o baja el volumen."""
        delta = 0
        if evento.direction == Gdk.ScrollDirection.UP:
            delta = 5
        elif evento.direction == Gdk.ScrollDirection.DOWN:
            delta = -5
        elif evento.direction == Gdk.ScrollDirection.SMOOTH:
            ok, _dx, dy = evento.get_scroll_deltas()
            if ok and dy:
                delta = -5 if dy > 0 else 5
        if delta:
            self._cambiar_volumen(delta)
        return True

    def _cambiar_volumen(self, delta):
        self._actividad_reproductor()
        valor = max(0, min(130, self._volumen.get_value() + delta))
        self._volumen.set_value(valor)
        self._volumen_cambiado(self._volumen, None, valor)
        if self._volumen_guardar_id:
            GLib.source_remove(self._volumen_guardar_id)
        self._volumen_guardar_id = GLib.timeout_add(800, self._volumen_soltado)

    def _mostrar_controles(self):
        if not self._en_reproductor or self._controles_visibles:
            return
        self._controles_visibles = True
        self._barra_superior.show()
        self._barra_inferior.show()
        self._cursor_video(True)

    def _ocultar_controles(self):
        if not self._en_reproductor or not self._controles_visibles:
            return
        self._controles_visibles = False
        self._sobre_controles = False
        self._barra_superior.hide()
        self._barra_inferior.hide()
        self._cursor_video(False)

    def _cursor_video(self, visible):
        ventana = self._video.get_window() if getattr(self, "_video", None) else None
        if ventana is None:
            return
        cursor = None
        if not visible:
            cursor = Gdk.Cursor.new_for_display(ventana.get_display(),
                                                Gdk.CursorType.BLANK_CURSOR)
        ventana.set_cursor(cursor)

    def _puede_ocultar_controles(self):
        if not self._controles_visibles or not self.player or not self.player.running:
            return False
        if (self._pausado or self._arrastrando or self._error_visible
                or self._sobre_controles or self._fin_panel.get_visible()):
            return False
        if self._menu_abierto is not None:
            return False
        return time.monotonic() - self._ultima_actividad >= self.OCULTAR_CONTROLES_TRAS

    # ------------------------------------------------------------------ estado
    def _tick(self):
        if not self._en_reproductor or not self.player:
            return False
        if not self.player.running:
            self._proceso_terminado()
            return False
        if self._video_incrustado and self._wid_mpv:
            actual = self._xid_actual()
            if actual and actual != self._wid_mpv:
                # GTK o el gestor de ventanas recreó la superficie X
                # (p. ej. al entrar en pantalla completa): reincrustar mpv
                # para que el video no se escape a una ventana aparte.
                self._reincrustar(actual)
                if not self.player:
                    return False
        pos, dur, pct = self.player.position()
        kind = self._player_ctx["kind"]
        if isinstance(pos, (int, float)) and pos >= 0:
            self._player_sub_widget.set_text(self._estado_subtitulo())
            if kind != "live":
                self._tiempo.set_text(formatear_tiempo(pos, horas=False))
                if isinstance(dur, (int, float)) and dur > 0:
                    self._duracion.set_text(formatear_tiempo(dur, horas=False))
                    if not self._arrastrando:
                        self._seek.set_value(max(0, min(1000, float(pct or 0) * 10)))
                    if self._siguiente and (dur - pos) <= 45:
                        if not self._siguiente_panel.get_visible():
                            self._siguiente_panel.show_all()
                self._guardar_progreso(pos, dur)
        if self._pausado != bool(self.player.get("pause")):
            self._pausado = bool(self.player.get("pause"))
            self._actualizar_boton_pausa()
            if self._pausado:
                self._mostrar_controles()
        if self._puede_ocultar_controles():
            self._ocultar_controles()
        return True

    def _reincrustar(self, xid):
        """Reincia mpv en una superficie X nueva conservando posición y pausa."""
        viejo = self.player
        live = self._player_ctx["kind"] == "live"
        pos = 0
        if not live:
            try:
                p, _d, _pct = viejo.position()
                if isinstance(p, (int, float)) and p > 0:
                    pos = p
            except Exception:  # noqa: BLE001
                pass
        pausado = self._pausado
        self._wid_mpv = xid
        try:
            viejo.stop()
        except Exception:  # noqa: BLE001
            pass
        try:
            self.player = MpvPlayer(wid=xid, volume=self.state.get("volumen", 100))
            self.player.start(self._player_url, start=pos, live=live, title=self._player_titulo,
                              audio=self.state.get("idioma_audio"),
                              subs=self.state.get("idioma_sub"))
            if pausado:
                self.player.command("set_property", "pause", True)
        except MpvError as error:
            self.player = None
            self._mostrar_error_player(str(error))
        return False

    def _estado_subtitulo(self):
        if self._player_ctx["kind"] == "live":
            return self._nombre_cat(self._player_ctx["row"])
        if self._pausado:
            return "En pausa"
        return self._player_sub

    def _guardar_progreso(self, pos, dur):
        if self._player_ctx["kind"] == "live":
            return
        ahora = time.time()
        if ahora - self._ultimo_guardado < 5:
            return
        self._ultimo_guardado = ahora
        self._persistir_progreso(pos, dur)

    def _persistir_progreso(self, pos, dur, final=False):
        kind = self._player_ctx["kind"]
        if kind == "live":
            return
        row = self._player_ctx["row"]
        llave = clave(kind, row)
        try:
            pos = int(pos or 0)
            dur = int(dur or 0)
        except (TypeError, ValueError):
            return
        if pos < 10:
            return
        if dur and pos >= dur - 45:
            self.state["progreso"].pop(llave, None)
            self._guardar_estado()
            return
        datos = {
            "kind": kind,
            "row": fila_segura(row),
            "seconds": pos,
            "duration": dur,
            "updated": int(time.time()),
        }
        self.state["progreso"].pop(llave, None)
        self.state["progreso"][llave] = datos
        if final:
            self._guardar_estado()

    def _proceso_terminado(self):
        codigo = self.player.returncode if self.player else None
        causa = self.player.causa() if self.player else None
        en_vivo = bool(self._player_ctx and self._player_ctx.get("kind") == "live")
        pos = dur = 0
        if self.player:
            p, d, _ = self.player.position()
            if isinstance(p, (int, float)):
                pos = p
            if isinstance(d, (int, float)):
                dur = d
        self._persistir_progreso(pos, dur, final=True)
        self._detener_reproductor(guardar=False)
        if codigo not in (0, None) or (en_vivo and causa):
            if en_vivo:
                respaldo = ("El canal dejó de transmitir. Vuelve a intentarlo o cambia "
                            "de canal con ↑ ↓.")
            else:
                respaldo = ("No se pudo reproducir este contenido. Comprueba tu conexión "
                            "o prueba otro título.")
            self._mostrar_error_player(causa or respaldo)
            return
        if self._siguiente:
            self._siguiente_episodio_ahora()
            return
        self._fin_titulo.set_text("Se terminó")
        self._fin_texto.set_text(self._player_titulo)
        actualizar_boton(self._fin_repetir, "Ver otra vez")
        self._fin_panel.show_all()
        self._fin_repetir.grab_focus()
        self._mostrar_controles()

    def _mostrar_error_player(self, mensaje):
        self._fin_titulo.set_text("No se pudo reproducir")
        self._fin_texto.set_text(mensaje)
        actualizar_boton(self._fin_repetir, "Reintentar")
        self._fin_panel.show_all()
        self._fin_repetir.grab_focus()
        self._error_visible = True
        self._mostrar_controles()

    def _repetir(self):
        ctx = self._player_ctx
        if not ctx:
            return
        fallo = self._error_visible
        self._reproducir(ctx["kind"], ctx["row"], resume=fallo, start=None if fallo else 0,
                         volver=ctx["volver"], serie=ctx.get("serie"),
                         temporada=ctx.get("temporada"),
                         episodios=ctx.get("episodios"))

    def _siguiente_episodio_ahora(self):
        siguiente = self._siguiente
        if not siguiente:
            return
        serie = self._player_ctx.get("serie") if self._player_ctx else None
        temporada = siguiente.get("season") or (
            self._player_ctx.get("temporada") if self._player_ctx else None)
        episodios = self._episodios_de_temporada(temporada)
        volver = self._player_ctx.get("volver") if self._player_ctx else None
        self._reproducir("episode", siguiente, resume=True, volver=volver,
                         serie=serie, temporada=temporada, episodios=episodios)

    def _episodios_de_temporada(self, temporada):
        grupos = getattr(self, "_serie_grupos", None)
        if grupos and str(temporada) in grupos:
            return grupos[str(temporada)]
        if self._player_ctx:
            return self._player_ctx.get("episodios") or []
        return []

    def _siguiente_episodio(self, kind, row, episodios, temporada):
        if kind != "episode":
            return None
        ident = str(row.get("id") or row.get("stream_id") or "")
        lista = list(episodios or [])
        for indice, episodio in enumerate(lista):
            if str(episodio.get("id") or episodio.get("stream_id") or "") == ident:
                if indice + 1 < len(lista):
                    return self._fila_episodio(lista[indice + 1], temporada)
                return self._siguiente_temporada(temporada, row)
        return None

    def _siguiente_temporada(self, temporada, row):
        grupos = getattr(self, "_serie_grupos", None)
        if not grupos:
            return None

        def orden(valor):
            return (0, int(valor)) if str(valor).isdigit() else (1, str(valor))

        temporadas = sorted(grupos, key=orden)
        try:
            indice = temporadas.index(str(temporada))
        except ValueError:
            return None
        if indice + 1 >= len(temporadas):
            return None
        siguiente = temporadas[indice + 1]
        lista = grupos[siguiente]
        if not lista:
            return None
        return self._fila_episodio(lista[0], siguiente)

    def _fila_episodio(self, episodio, temporada):
        serie = self._player_ctx.get("serie") if self._player_ctx else {}
        serie = serie or {}
        return dict(
            episodio,
            name=episodio.get("title") or serie.get("name") or "Episodio",
            series_name=serie.get("name"),
            series_id=serie.get("series_id"),
            cover=serie.get("cover"),
            season=episodio.get("season") or temporada,
            episode_num=episodio.get("episode_num"),
        )

    # ------------------------------------------------------------------ títulos
    def _titulo_reproductor(self, kind, row, serie):
        if kind == "episode":
            return titulo_visible(serie or {}) or row.get("series_name") or row.get("name") or "Capítulo"
        return (titulo_visible(row) if kind == "movie" else row.get("name")) or APP

    def _subtitulo_reproductor(self, kind, row, serie, temporada):
        if kind == "live":
            return self._nombre_cat(row)
        if kind == "movie":
            return "  ·  ".join(p for p in ("Película", anio_de(row)) if p)
        nombre = limpiar_titulo_episodio(row.get("name"), (serie or {}).get("name")
                                         or row.get("series_name") or "")
        return (f"T{temporada or row.get('season') or '?'} E{row.get('episode_num') or '?'}"
                f"  ·  {nombre}")

    # ------------------------------------------------------------------ salida
    def _salir_reproductor(self):
        ctx = self._player_ctx
        volver = ctx.get("volver") if ctx else None
        self._detener_reproductor(guardar=True)
        self._restaurar_ventana()
        self._en_reproductor = False
        self._cambio = "entrada"
        self._player_ctx = None
        self._siguiente = None
        if volver:
            volver()
        elif self.api:
            self.go("Inicio")

    def _detener_reproductor(self, guardar=True):
        self._zap_reiniciar()
        if self._tick_id:
            GLib.source_remove(self._tick_id)
            self._tick_id = None
        if guardar and self.player and self._player_ctx:
            try:
                pos, dur, _ = self.player.position()
                self._persistir_progreso(pos, dur, final=True)
            except Exception:  # noqa: BLE001
                pass
        if self.player:
            try:
                self.player.stop()
            except Exception:  # noqa: BLE001
                pass
            self.player = None
        self._arrastrando = False
        self._pausado = False
        self._wid_mpv = None

    # ------------------------------------------------------------------ teclado
    def _tecla_reproductor(self, evento):
        self._actividad_reproductor()
        if self._fin_panel.get_visible() and evento.keyval in (
                Gdk.KEY_Left, Gdk.KEY_Right, Gdk.KEY_Return, Gdk.KEY_KP_Enter, Gdk.KEY_space):
            # Terminó o falló: las flechas eligen entre sus botones y Enter los pulsa.
            self._modo_teclado(True)
            if evento.keyval in (Gdk.KEY_Left, Gdk.KEY_Right):
                self._fin_panel.child_focus(Gtk.DirectionType.LEFT if evento.keyval == Gdk.KEY_Left
                                            else Gtk.DirectionType.RIGHT)
                return True
            return False
        if self._player_ctx and self._player_ctx.get("kind") == "live":
            manejada = self._tecla_zapping(evento)
            if manejada is not None:
                return manejada
        if evento.keyval in (Gdk.KEY_plus, Gdk.KEY_KP_Add, Gdk.KEY_equal):
            self._cambiar_volumen(5)
            return True
        if evento.keyval in (Gdk.KEY_minus, Gdk.KEY_KP_Subtract):
            self._cambiar_volumen(-5)
            return True
        if evento.keyval == Gdk.KEY_Escape:
            ventana = self.get_window()
            if ventana and ventana.get_state() & Gdk.WindowState.FULLSCREEN:
                self._alternar_pantalla()
            else:
                self._salir_reproductor()
            return True
        if evento.keyval in (Gdk.KEY_space, Gdk.KEY_p):
            self._alternar_pausa()
            return True
        if evento.keyval in (Gdk.KEY_Left, Gdk.KEY_Right):
            self._saltar(-10 if evento.keyval == Gdk.KEY_Left else 10)
            return True
        if evento.keyval in (Gdk.KEY_Up, Gdk.KEY_Down):
            self._cambiar_volumen(5 if evento.keyval == Gdk.KEY_Up else -5)
            return True
        if evento.keyval in (Gdk.KEY_f, Gdk.KEY_F, Gdk.KEY_F11):
            self._alternar_pantalla()
            return True
        if evento.keyval in (Gdk.KEY_m, Gdk.KEY_M):
            self._alternar_silencio()
            return True
        if evento.keyval in (Gdk.KEY_a, Gdk.KEY_A, Gdk.KEY_s, Gdk.KEY_S):
            self._menu_pistas("audio" if evento.keyval in (Gdk.KEY_a, Gdk.KEY_A) else "sub")
            return True
        if evento.keyval in (Gdk.KEY_n, Gdk.KEY_N):
            self._siguiente_episodio_ahora()
            return True
        if evento.keyval in (Gdk.KEY_q, Gdk.KEY_Q):
            self._salir_reproductor()
            return True
        return False
