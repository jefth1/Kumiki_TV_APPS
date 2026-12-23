#!/usr/bin/env python3
"""kumikiTV · cliente Xtream con reproductor mpv integrado."""
import os
import sys

# mpv se incrusta en una superficie X11; en Wayland se usa XWayland.
if os.name == "posix" and os.getenv("DISPLAY"):
    os.environ.setdefault("GDK_BACKEND", "x11")

import hashlib
import json
import re
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from threading import Thread

import gi
gi.require_version("Gtk", "3.0")
gi.require_version("Gdk", "3.0")
gi.require_version("PangoCairo", "1.0")
from gi.repository import Gdk, GLib, Gtk  # noqa: E402

import carteles  # noqa: E402
import fuentes  # noqa: E402
import medidas  # noqa: E402
import sello  # noqa: E402
import sesion  # noqa: E402
from actualizador import ActualizadorMixin  # noqa: E402
from armazon import SECCIONES, ArmazonMixin, FondoCompleto  # noqa: E402
from catalogo import CatalogoMixin  # noqa: E402
from componentes import (boton, caja, clases, entera, etiqueta, meter,  # noqa: E402
                         poner_clase)
from comun import APP, ROOT, VERSION, carpeta_app  # noqa: E402
from cuenta import CuentaMixin  # noqa: E402
from detalle import DetalleMixin  # noqa: E402
from envivo import EnVivoMixin  # noqa: E402
from medidas import e  # noqa: E402
from player import PlayerMixin  # noqa: E402
from servicio import Servicio, cuenta_hypnotix  # noqa: E402
from vistas import VistasMixin  # noqa: E402

BAJA = 740      # por debajo de este alto la cabecera se hace más corta


class Ventana(ArmazonMixin, CatalogoMixin, EnVivoMixin, VistasMixin, DetalleMixin, CuentaMixin,
              PlayerMixin, ActualizadorMixin, Gtk.Window):
    def __init__(self, auto_hypnotix=False):
        super().__init__(title=APP)
        self.set_default_size(1280, 840)
        self.set_size_request(1024, 640)
        self.set_position(Gtk.WindowPosition.CENTER)
        if os.name == "nt":
            # En una laptop de 1366×768 la ventana no cabe entera: se maximiza.
            pantalla = Gdk.Display.get_default()
            area = (pantalla.get_primary_monitor() or pantalla.get_monitor(0)).get_workarea()
            if area.width < 1320 or area.height < 880:
                self.maximize()
        self.set_icon_list([sello.icono(t) for t in (16, 32, 48, 64, 128, 256)])

        self._compacto = False
        self._cargar_css()
        self.api = None
        self.info = {}
        self._conectando = False
        self.series_cache, self.movie_cache, self.epg_cache = {}, {}, {}
        self._olvidar_catalogo()
        self.statefile = None
        self.state = {"favoritos": [], "progreso": {}, "volumen": 100}

        # Navegación
        self.ticket = 0                 # cambia con cada pantalla: descarta respuestas viejas
        self.tab_actual = self._vista = None
        self._tab_anterior = "Inicio"
        self._cine_tab = "Películas"
        self._cambio, self._heroe = None, None
        self._detalle_actual = self._cartel_ficha = self._serie_zona = None
        self._origen_ficha, self._fichas = "Inicio", []
        self._scroll = self._rejilla = self._riel = self._cine = self._zona_busqueda = None
        self._banda_sub = None
        self._consulta = ""
        self.filtros, self._lugares, self._focos = {}, {}, {}
        self._ignorar_busqueda = False
        self._search_timer = self._toast_timer = None

        self.epg_pool = ThreadPoolExecutor(max_workers=4)

        self.player = None
        self._en_reproductor = False
        self._player_ctx = None
        self._volver_reproductor = None
        self._tick_id = None
        self._hide_id = None
        self._next_id = None
        self._ultimo_guardado = 0
        self._pausado = False
        self._arrastrando = False
        self._siguiente = None
        self._wid_mpv = None
        self._fin_pendiente = False
        self._error_visible = False
        self._cursor_oculto = False
        self._pantalla_menu = False
        self._controles_visibles = True
        self._sobre_controles = False
        self._ultimo_puntero = None
        self._ultima_actividad = 0

        self.headerbar = self._construir_header()
        self.set_titlebar(self.headerbar)
        self._construir_shell()
        self.connect("destroy", self._cerrar)
        self.connect("key-press-event", self._tecla)
        # El contorno de foco solo aparece al navegar con teclado; un clic lo oculta.
        # Fase de captura: se entera del clic aunque lo consuma un botón hijo.
        self._clic_oculta_foco = Gtk.GestureMultiPress.new(self)
        self._clic_oculta_foco.set_propagation_phase(Gtk.PropagationPhase.CAPTURE)
        self._clic_oculta_foco.set_button(0)
        self._clic_oculta_foco.connect("pressed", lambda *_: self._modo_teclado(False))
        self.add_events(Gdk.EventMask.POINTER_MOTION_MASK)
        self.connect("motion-notify-event", self._movimiento_reproductor)
        self.connect("window-state-event", self._estado_ventana)
        self.connect("size-allocate", self._programar_escala)
        self._empezar_bienvenida()
        self.show_all()
        # Solo para desarrollo: KUMIKITV_CAPTURA=/ruta.png guarda la ventana con SIGUSR1.
        self._ruta_captura = os.getenv("KUMIKITV_CAPTURA")
        if self._ruta_captura:
            try:
                import signal
                GLib.unix_signal_add(GLib.PRIORITY_DEFAULT, signal.SIGUSR1, self._captura)
                # Broadway no activa la ventana: se simula para ver el foco.
                GLib.timeout_add(1500, self._simular_activa)
                tamano = os.getenv("KUMIKITV_TAMANO")
                if tamano:
                    self.resize(*[int(x) for x in tamano.split("x")])
                teclas = os.getenv("KUMIKITV_TECLAS")
                if teclas:
                    GLib.timeout_add(int(os.getenv("KUMIKITV_TECLAS_ESPERA", "7000")),
                                     self._simular_teclas, teclas.split(","))
            except Exception:  # noqa: BLE001
                pass
        self._modo_teclado(False)
        GLib.idle_add(self._arrancar, auto_hypnotix)

    def _captura(self):
        try:
            ventana = self.get_window()
            if ventana is not None:
                ancho, alto = ventana.get_width(), ventana.get_height()
                pix = Gdk.pixbuf_get_from_window(ventana, 0, 0, ancho, alto)
                if pix is not None:
                    pix.savev(self._ruta_captura, "png", [], [])
        except Exception:  # noqa: BLE001
            pass
        return True

    # ------------------------------------------------------------------ arranque
    def _cargar_css(self):
        self._css = (ROOT / "interfaz.css").read_text(encoding="utf-8")
        self._css_proveedor = Gtk.CssProvider()
        Gtk.StyleContext.add_provider_for_screen(
            Gdk.Screen.get_default(), self._css_proveedor, Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION)
        self._escala_id = None
        self._aplicar_css(1.0)

    def _aplicar_css(self, factor):
        """La hoja de estilo con sus medidas multiplicadas por la escala de la ventana."""
        css = self._css if factor == 1.0 else re.sub(
            r"(\d+(?:\.\d+)?)px", lambda m: m[0] if float(m[1]) <= 1
            else f"{round(float(m[1]) * factor)}px", self._css)
        try:
            self._css_proveedor.load_from_data(css.encode("utf-8"))
        except GLib.Error as error:
            print(f"{APP}: error de CSS:", error, file=sys.stderr)

    def _programar_escala(self, *_):
        if self._escala_id is None:
            self._escala_id = GLib.timeout_add(160, self._aplicar_escala)
        return False

    def _aplicar_escala(self):
        """Todo se diseña a 840 px de alto; en una TV 1080p crece en proporción."""
        if self.escenario.cambio is not None:
            return True         # a media animación no: se intenta en un momento
        self._escala_id = None
        ancho, alto = self.get_size()  # sin las sombras de la decoración
        justo = max(1.0, min(1.6, alto / medidas.ALTO_DISENO, ancho / 1060))
        # Con margen: la barra crece con la escala y movería la medida de regreso, sin parar.
        factor = medidas.factor if abs(justo - medidas.factor) < 0.04 else round(justo * 20) / 20
        compacto = alto < BAJA + (24 if self._compacto else 0)
        if factor == medidas.factor and compacto == self._compacto:
            return False
        self._compacto = compacto
        poner_clase(self, "compacto", compacto)
        if factor != medidas.factor:
            medidas.poner(factor)
            self._medir_fijas()
            self._aplicar_css(factor)
        self._rearmar()
        return False

    def _arrancar(self, auto_hypnotix):
        self._cambio = "vista"
        # La primera búsqueda de versión espera a que la app ya esté en pantalla.
        GLib.timeout_add(3500, lambda: self._vigilar_versiones() and False)
        carteles.pool.submit(carteles.limpiar_disco)
        if auto_hypnotix:
            self._mensaje_bienvenida("Conectando…")
            self._hilo(cuenta_hypnotix, lambda c: self._conectar(*c, silencioso=True),
                       lambda mensaje: self.tras_bienvenida(lambda: self.account(mensaje)))
        elif not sesion.disponible():
            self.tras_bienvenida(self.account)
        else:
            self._intentar_sesion()
        return False

    def _intentar_sesion(self):
        self._mensaje_bienvenida("Conectando…")

        def listo(datos):
            if datos:
                self._conectar(datos["servidor"], datos["usuario"], datos["clave"],
                               silencioso=True)
            else:
                self.tras_bienvenida(self.account)

        self._hilo(sesion.cargar, listo, lambda _m: self.tras_bienvenida(self.account))

    def _conectar(self, servidor, usuario, clave_acceso, recordar=True, silencioso=False):
        if self._conectando:
            return
        try:
            api = Servicio(servidor, usuario, clave_acceso)
        except ValueError as error:
            self._fallo_conexion(str(error), silencioso)
            return
        self._conectando = True
        if not silencioso:
            self._cargando_login(True)

        def trabajo():
            try:
                info = api.cuenta()
            except Exception as error:  # noqa: BLE001
                mensaje = (str(error) if isinstance(error, ValueError)
                           else "No se pudo conectar con el proveedor.")
                GLib.idle_add(self._fallo_conexion, mensaje, silencioso)
                return
            # El llavero puede tardar: se guarda aquí, sin detener la ventana.
            guardada = True
            if not silencioso:
                guardada = sesion.guardar(api.base, api.usuario, clave_acceso) if recordar \
                    else (sesion.borrar(), True)[1]
            GLib.idle_add(self._login_ok, api, info, guardada)

        Thread(target=trabajo, daemon=True).start()

    def _login_ok(self, api, info, guardada):
        self._conectando = False
        self.api = api
        self.info = info
        self.statefile = carpeta_app(GLib.get_user_data_dir()) / (self._identidad() + ".json")
        self._cargar_estado()
        self._olvidar_catalogo()
        vista = os.getenv("KUMIKITV_VIEW")
        ya = []

        def abrir():
            if ya or api is not self.api:
                return
            ya.append(True)
            self._cambio = "telon"
            self._actualizar_chrome()
            self._revelar_nav()
            if vista and self.catalogo_cargado:
                self._aplicar_vista_prueba(vista)
            else:
                self.go("Inicio")
            if not guardada:
                self._notificar("No se pudo guardar tu cuenta en esta computadora", "error")

        def llego():
            if ya and api is self.api:
                self._refrescar_vista(suave=True)       # se abrió antes: ahora se llena
            else:
                abrir()

        # Con la copia del catálogo en disco se abre de una vez con todo; si hay que bajarlo,
        # no se hace esperar: Inicio se va llenando.
        self._asegurar_catalogo(callback=lambda: self.tras_bienvenida(llego))
        GLib.timeout_add(60000 if vista else 900, lambda: self.tras_bienvenida(abrir) and False)
        return False

    def _fallo_conexion(self, mensaje, silencioso):
        self._conectando = False
        if not silencioso and self._vista == "Mi cuenta":
            self._mostrar_error_login(mensaje)
        elif silencioso and "rechaz" not in mensaje and "autoriz" not in mensaje:
            self.tras_bienvenida(lambda: self._sin_conexion(mensaje))
        else:
            self.tras_bienvenida(lambda: self.account(mensaje))
        return False

    def _sin_conexion(self, mensaje):
        """Hay una cuenta guardada pero el servidor no contesta: no se pide volver a escribirla."""
        self.tab_actual = None
        self._cambio = "telon"
        raiz = self._pagina_sin_scroll()
        self.escenario.fondo = FondoCompleto(self)
        panel = clases(caja(True, 10), "acceso")
        panel.set_halign(Gtk.Align.START)
        panel.set_valign(Gtk.Align.CENTER)
        panel.set_margin_start(e(72))
        etiqueta(panel, "No pudimos conectar", "titulo-panel")
        etiqueta(panel, mensaje, "muted", wrap=True, max_chars=38)
        acciones = caja(False, 10)
        acciones.set_margin_top(e(12))

        def reintentar():
            for b in acciones.get_children():
                b.set_sensitive(False)
            self._intentar_sesion()

        boton(acciones, "Reintentar", reintentar, "primary", icono_nombre="reiniciar",
              recortar=False)
        boton(acciones, "Entrar con otra cuenta", self.account, "ghost", recortar=False)
        meter(panel, acciones)
        meter(raiz, panel, True, False)
        self.show_all()

    def _medir_fluidez(self):
        """Solo para desarrollo: anota en KUMIKITV_FLUIDEZ cuánto tarda cada cuadro al navegar."""
        cuadros, medidas_, pasos = [], [], iter((
            ("a TV en vivo", lambda: self.go("TV en vivo")), ("a Películas", lambda: self.go("Películas")),
            ("abrir ficha", lambda: self.detail("movie", self.rows["movie"][0])),
            ("cerrar ficha", self._cerrar_ficha), ("a Inicio", lambda: self.go("Inicio"))))

        def siguiente(anterior=None):
            if anterior and len(cuadros) > 2:
                tiempos = sorted((b - a) * 1000 for a, b in zip(cuadros, cuadros[1:]))
                medidas_.append(f"{anterior}: {len(tiempos)} cuadros, a la mitad "
                                f"{tiempos[len(tiempos) // 2]:.0f} ms, el peor {tiempos[-1]:.0f} ms")
            nombre, accion = next(pasos, (None, None))
            if accion is None:
                Path(os.environ["KUMIKITV_FLUIDEZ"]).write_text("\n".join(medidas_), encoding="utf-8")
                return False
            cuadros[:] = [time.monotonic()]
            accion()
            GLib.timeout_add(700, siguiente, nombre)
            return False

        self.add_tick_callback(lambda *_: cuadros.append(time.monotonic()) or True)
        GLib.timeout_add(3000, siguiente)

    def _aplicar_vista_prueba(self, vista):
        """Solo para desarrollo y capturas: KUMIKITV_VIEW=live|movie|..."""
        try:
            if vista == "fluidez":
                self.go("Inicio")
                self._medir_fluidez()
            elif vista in ("live", "movie", "series", "medias", "lista", "account"):
                self.go({"live": "TV en vivo", "movie": "Películas", "series": "Series",
                         "medias": "A medias", "lista": "Mi lista",
                         "account": "Mi cuenta"}[vista])
            elif vista.startswith("search:"):
                self._volver_a_resultados(vista.split(":", 1)[1])
            elif vista.startswith("detail:"):
                _, kind, ident = vista.split(":", 2)
                campo = "series_id" if kind == "series" else "stream_id"
                row = next((r for r in self.rows.get(kind, [])
                            if str(r.get(campo)) == str(ident)), None)
                if row:
                    self.detail(kind, row)
            elif vista.startswith("play:"):
                _, kind, ident = vista.split(":", 2)
                campo = "series_id" if kind == "series" else "stream_id"
                row = next((r for r in self.rows.get(kind, [])
                            if str(r.get(campo)) == str(ident)), None)
                if row:
                    self._reproducir(kind, row, resume=False, start=0,
                                     volver=lambda: self.go("Inicio"))
        except Exception as error:  # noqa: BLE001
            print("KUMIKITV_VIEW:", error, file=sys.stderr, flush=True)

    def _simular_teclas(self, nombres):
        """Solo capturas: pulsa teclas (KUMIKITV_TECLAS=Down,Down,f) una cada 250 ms."""
        if not nombres:
            return False
        evento = Gdk.Event.new(Gdk.EventType.KEY_PRESS)
        evento.key.window = self.get_window()
        evento.key.keyval = Gdk.keyval_from_name(nombres[0])
        evento.key.send_event = 1
        if not self._tecla(self, evento.key):
            self.propagate_key_event(evento.key)
        GLib.timeout_add(250, self._simular_teclas, nombres[1:])
        return False

    def _simular_activa(self):
        ventana = self.get_window()
        if ventana is not None and not self.is_active():
            evento = Gdk.Event.new(Gdk.EventType.FOCUS_CHANGE)
            evento.focus_change.window = ventana
            evento.focus_change.in_ = 1
            evento.focus_change.send_event = 1
            self.event(evento)
        return True

    # ------------------------------------------------------------------ identidad
    def _identidad(self):
        return hashlib.sha256((self.api.base + "\n" + self.api.usuario).encode()).hexdigest()

    def _cargar_estado(self):
        self.state = {"favoritos": [], "progreso": {}, "volumen": 100, "recientes": [],
                      "envivo_cat": "all", "idioma_audio": None, "idioma_sub": None}
        try:
            datos = json.loads(self.statefile.read_text(encoding="utf-8"))
            if isinstance(datos, dict):
                self.state["favoritos"] = [str(x) for x in datos.get("favoritos") or []]
                self.state["recientes"] = [str(x) for x in datos.get("recientes") or []
                                           if str(x).startswith("live:")][:12]
                self.state["envivo_cat"] = str(datos.get("envivo_cat") or "all")
                for campo in ("idioma_audio", "idioma_sub"):
                    idioma = str(datos.get(campo) or "")
                    if re.fullmatch(r"[A-Za-z-]{2,12}", idioma):
                        self.state[campo] = idioma
                progreso = datos.get("progreso")
                self.state["progreso"] = progreso if isinstance(progreso, dict) else {}
                try:
                    self.state["volumen"] = max(0, min(130, int(datos.get("volumen", 100))))
                except (TypeError, ValueError):
                    self.state["volumen"] = 100
        except (OSError, ValueError):
            pass

    def _guardar_estado(self):
        if not self.statefile:
            return
        try:
            self.statefile.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
            temporal = self.statefile.with_suffix(".tmp")
            temporal.write_text(json.dumps(self.state, ensure_ascii=False), encoding="utf-8")
            temporal.replace(self.statefile)
        except OSError:
            pass

    # ------------------------------------------------------------------ navegación
    def go(self, tab):
        if not self.api:
            self.account()
            return
        self._cancelar_busqueda()
        self._poner_busqueda("")
        if (tab == self._vista and self._cambio == "vista" and not self._detalle_actual
                and not self._en_reproductor):
            # Ya está aquí: solo regresa al principio.
            lista = self._rejilla.desplazar if self._rejilla else getattr(self._scroll, "suave", None)
            if lista is not None:
                lista.ir(0)
            return
        self._abrir_seccion(tab)

    def _abrir_seccion(self, tab):
        if tab == "TV en vivo":
            self.envivo()
        elif tab in SECCIONES:
            self.library(tab)
        elif tab == "Mi cuenta":
            self.account()
        else:
            self.home()

    def _refrescar_vista(self, suave=False):
        """Vuelve a armar la pantalla actual, en el mismo lugar."""
        if self._en_reproductor or not self.api or self._detalle_actual:
            return
        self._otra_vez("fundido" if suave else None)

    def _rearmar(self):
        """Cambió la escala: las medidas de la pantalla ya no son las mismas."""
        if self._en_reproductor or self._vista is None:
            self.repintar_barra()
        elif self._detalle_actual:
            self._cambio = None
            self._abrir_ficha(*self._ficha)
        else:
            self._otra_vez(None)

    def _otra_vez(self, cambio):
        self._cambio = cambio
        if self._vista == "Buscar":
            self._zona_busqueda = None
            self.results(self._consulta)
        else:
            self._cine = None
            self._abrir_seccion(self._vista)

    def _actualizar_nav(self, tab):
        self._nav_box.elegir(SECCIONES.get(tab, tab))
        poner_clase(self._btn_cuenta, "active", tab == "Mi cuenta")

    def _actualizar_chrome(self):
        conectado = self.api is not None
        for widget in (self._nav_box, self.search, self._btn_cuenta):
            # Tienen no_show_all: show_all() no las toca y se muestran a mano.
            widget.set_visible(conectado)
            widget.set_opacity(1.0)
        for b in self._nav_box.get_children():
            b.show_all()

    # ------------------------------------------------------------------ vistas base
    def _restaurar_ventana(self):
        self._en_reproductor = False
        try:
            # El reproductor quita la decoración (y con ella la barra de
            # pestañas); hay que devolverla al volver al menú.
            self.set_decorated(True)
            self.headerbar.show()
            # El menú vuelve al modo de pantalla que tenía antes de reproducir.
            if self._pantalla_menu and not self._es_pantalla_completa():
                self.fullscreen()
            elif not self._pantalla_menu and self._es_pantalla_completa():
                self.unfullscreen()
            self.set_title(APP)
        except Exception:  # noqa: BLE001
            pass
        self.show_all()
        self._ubicar_header()

    # ------------------------------------------------------------------ pantalla completa
    def _es_pantalla_completa(self):
        ventana = self.get_window()
        return bool(ventana and ventana.get_state() & Gdk.WindowState.FULLSCREEN)

    def _alternar_pantalla_menu(self):
        self._pantalla_menu = not self._es_pantalla_completa()
        if self._pantalla_menu:
            self.fullscreen()
        else:
            self.unfullscreen()

    def _estado_ventana(self, _widget, evento):
        if not evento.changed_mask & Gdk.WindowState.FULLSCREEN:
            return False
        if self._en_reproductor:
            self._actualizar_boton_pantalla()
        else:
            # Incluye entrar/salir con atajos del gestor de ventanas.
            self._pantalla_menu = bool(evento.new_window_state
                                       & Gdk.WindowState.FULLSCREEN)
            self._ubicar_header()
        return False

    def _ubicar_header(self):
        """Pone las piezas de la barra en la de título o en la interna."""
        en_menu = not self._en_reproductor
        interna = en_menu and self._pantalla_menu
        destino = self._header_fs if interna else self.headerbar
        piezas = self._header_inicio + self._header_fin
        if any(p.get_parent() is not destino for p in piezas):
            for pieza in piezas:
                padre = pieza.get_parent()
                if padre is not None and padre is not destino:
                    padre.remove(pieza)
            for pieza in self._header_inicio:
                if pieza.get_parent() is None:
                    destino.pack_start(pieza)
            for pieza in self._header_fin:
                if pieza.get_parent() is None:
                    destino.pack_end(pieza)
        self._header_fs.set_visible(interna)
        self._btn_pantalla_menu.get_child().poner("reducir" if interna else "completa")
        self._btn_pantalla_menu.set_tooltip_text(
            "Salir de pantalla completa (F11)" if interna else "Pantalla completa (F11)")
        self._mostrar_aviso()

    def _hilo(self, trabajo, listo, fallo=None):
        ticket = self.ticket

        def ejecutar():
            try:
                resultado = trabajo()
            except Exception as error:  # noqa: BLE001
                mensaje = str(error) if isinstance(error, ValueError) else "No se pudo completar la operación."
                GLib.idle_add(self._hilo_fallo, ticket, mensaje, fallo)
            else:
                GLib.idle_add(self._hilo_listo, ticket, resultado, listo)

        Thread(target=ejecutar, daemon=True).start()

    def _hilo_listo(self, ticket, resultado, listo):
        if ticket == self.ticket and listo:
            listo(resultado)
        return False

    def _hilo_fallo(self, ticket, mensaje, fallo):
        if ticket == self.ticket and fallo:
            fallo(mensaje)
        return False

    # ------------------------------------------------------------------ búsqueda
    def _buscar_tecleado(self, entrada):
        if self._ignorar_busqueda:
            return
        texto = entrada.get_text().strip()
        self._cancelar_busqueda()
        if texto:
            self._search_timer = GLib.timeout_add(220, self._lanzar_busqueda, texto)
        elif self.tab_actual == "Buscar":
            self._limpiar_busqueda()

    def _lanzar_busqueda(self, texto):
        self._search_timer = None
        if texto and self.api:
            if self.tab_actual != "Buscar":
                self._tab_anterior = self.tab_actual
            self.results(texto)
        return False

    def _cancelar_busqueda(self):
        if self._search_timer:
            GLib.source_remove(self._search_timer)
            self._search_timer = None

    def _poner_busqueda(self, texto):
        """Escribe en el buscador sin que se lance otra búsqueda."""
        self._ignorar_busqueda = True
        self.search.set_text(texto)
        self._ignorar_busqueda = False

    def _limpiar_busqueda(self):
        if self.tab_actual == "Buscar":
            self.go(self._tab_anterior or "Inicio")
        else:
            self._cancelar_busqueda()
            self._poner_busqueda("")

    # ------------------------------------------------------------------ teclado
    def _tecla(self, _widget, evento):
        k = evento.keyval
        control = bool(evento.state & Gdk.ModifierType.CONTROL_MASK)
        alt = bool(evento.state & Gdk.ModifierType.MOD1_MASK)
        if self._en_reproductor:
            return self._tecla_reproductor(evento)
        if k in (Gdk.KEY_Tab, Gdk.KEY_ISO_Left_Tab, Gdk.KEY_Left, Gdk.KEY_Right, Gdk.KEY_Up,
                 Gdk.KEY_Down, Gdk.KEY_Page_Up, Gdk.KEY_Page_Down):
            self._modo_teclado(True)
        if control and k in (Gdk.KEY_k, Gdk.KEY_K, Gdk.KEY_f, Gdk.KEY_F) and self.api:
            self.search.grab_focus()
            self.search.select_region(0, -1)
            return True
        if (self.tab_actual == "TV en vivo" and not control and not alt
                and self._tecla_envivo(evento)):
            return True
        if k == Gdk.KEY_F11:
            self._alternar_pantalla_menu()
            return True
        if k == Gdk.KEY_Escape or (alt and k == Gdk.KEY_Left):
            if self._detalle_actual:
                self._cerrar_ficha()
                return True
            if self.tab_actual == "Buscar":
                self._limpiar_busqueda()
                return True
            if k == Gdk.KEY_Escape and self._es_pantalla_completa():
                self._alternar_pantalla_menu()
                return True
        if not control and not alt and self._flechas(evento):
            return True
        if k == Gdk.KEY_question and not isinstance(self.get_focus(), Gtk.Entry):
            self._mostrar_atajos()
            return True
        return False

    def _mostrar_atajos(self):
        dialogo = Gtk.Dialog(title="Atajos del teclado", transient_for=self, modal=True)
        dialogo.add_button("Cerrar", Gtk.ResponseType.CLOSE)
        cuerpo = caja(False, 48, margen=28)
        grupos = [
            [("Para moverte", [
                ("← ↑ ↓ →", "Ir de una cosa a otra"),
                ("Enter", "Abrir o ver"),
                ("Esc", "Volver"),
                ("Ctrl K", "Buscar"),
                ("Menú", "Opciones de lo que dejaste a medias"),
                ("F11", "Pantalla completa"),
            ]), ("En TV en vivo", [
                ("146  Enter", "Ir directo a un canal"),
                ("F", "Guardar en Mis canales"),
                ("Re Pág  Av Pág", "Bajar o subir más rápido"),
                ("Retroceso", "Volver al canal anterior"),
            ])],
            [("Mientras ves algo", [
                ("Espacio", "Pausar o continuar"),
                ("←  →", "Regresar o adelantar 10 segundos"),
                ("↑  ↓", "Volumen; en un canal, cambiar de canal"),
                ("+  −", "Volumen"),
                ("M", "Silenciar"),
                ("A", "Cambiar el audio"),
                ("S", "Cambiar los subtítulos"),
                ("N", "Siguiente capítulo"),
                ("Enter", "En un canal, ver la lista de canales"),
                ("F", "Pantalla completa"),
                ("Esc", "Salir"),
            ])],
        ]
        for columna in grupos:
            lado = meter(cuerpo, caja(True, 14))
            for titulo, filas in columna:
                etiqueta(lado, titulo, "seccion")
                tabla = Gtk.Grid(row_spacing=e(10), column_spacing=e(18))
                tabla.set_margin_bottom(e(12))
                for i, (tecla, accion) in enumerate(filas):
                    widget = entera(etiqueta(None, tecla, "tecla", xalign=0.5))
                    widget.set_halign(Gtk.Align.START)
                    tabla.attach(widget, 0, i, 1, 1)
                    tabla.attach(entera(etiqueta(None, accion, "cuerpo")), 1, i, 1, 1)
                meter(lado, tabla)
        dialogo.get_content_area().add(cuerpo)
        dialogo.show_all()
        dialogo.run()
        dialogo.destroy()

    # ------------------------------------------------------------------ cierre
    def _cerrar(self, *_):
        self._reloj_noche.parar()
        try:
            self._detener_reproductor(guardar=True)
        except Exception:  # noqa: BLE001
            pass
        for pool in (self.epg_pool, carteles.pool):
            pool.shutdown(wait=False, cancel_futures=True)
        Gtk.main_quit()


def main():
    if "--version" in sys.argv:
        print(f"{APP} {VERSION}")
        return
    if "--help" in sys.argv or "-h" in sys.argv:
        print(f"{APP} · cliente Xtream con reproductor integrado\n"
              "Uso: reproductor.py [--hypnotix] [--no-keyring]\n"
              "  --hypnotix   conecta con el proveedor activo de Hypnotix\n"
              "  --no-keyring no lee ni guarda la sesión en el llavero")
        return
    if "--no-keyring" in sys.argv:
        os.environ["KUMIKITV_NO_KEYRING"] = "1"
    # Los hilos que leen el catálogo ceden el turno seguido: la ventana no se atora.
    sys.setswitchinterval(0.001)
    fuentes.registrar()
    Ventana(auto_hypnotix="--hypnotix" in sys.argv)
    Gtk.main()


if __name__ == "__main__":
    main()
