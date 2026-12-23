"""Zapping en vivo: cambiar de canal sin salir del video.

↑/↓ (o RePág/AvPág) cambian de canal dentro de la lista filtrada de la guía,
Enter abre la lista de canales sobre el video, los números sintonizan directo
y Retroceso vuelve al canal anterior. Todo lo que se ve encima lo dibuja mpv.
"""
import time

from gi.repository import Gdk, GLib

import placa_osd
from util import clave, limpiar_categoria

OSD_PLACA = 1
OSD_NUMERO = 2
PLACA_MS = 3200
PANEL_MS = 9000
NUMERO_MS = 1500
CARGA_MS = 320     # mantener ↑ recorre la placa sin abrir cada canal


def digito(keyval):
    if Gdk.KEY_0 <= keyval <= Gdk.KEY_9:
        return str(keyval - Gdk.KEY_0)
    if Gdk.KEY_KP_0 <= keyval <= Gdk.KEY_KP_9:
        return str(keyval - Gdk.KEY_KP_0)
    return None


class ZappingMixin:
    # -------------------------------------------------------------- estado
    def _zap_reiniciar(self):
        for nombre in ("_zap_osd_timer", "_zap_num_timer", "_zap_carga_timer"):
            ident = getattr(self, nombre, None)
            if ident:
                GLib.source_remove(ident)
            setattr(self, nombre, None)
        self._zap_panel = None
        self._zap_num = ""

    def _zap_canales(self):
        lista = getattr(self, "_zap_lista", None) or []
        if not lista:
            lista = self._canales_visibles()
        return lista

    def _zap_indice(self, lista, row):
        k = clave("live", row)
        return next((i for i, r in enumerate(lista) if clave("live", r) == k), None)

    def _zap_epg(self, row):
        guardado = self.epg_cache.get(row.get("stream_id"))
        if guardado and guardado[0] > time.time():
            return guardado[1], guardado[2]
        return None, None

    def _zap_pedir_epg(self, row, al_llegar):
        """Pide la guía de un canal (si publica) y avisa cuando llega."""
        if not row.get("epg_channel_id") or not self.api:
            return
        canal = row.get("stream_id")
        guardado = self.epg_cache.get(canal)
        if guardado and guardado[0] > time.time():
            return
        api = self.api
        from servicio import programa_actual

        def trabajo():
            try:
                datos = api.pedir("get_short_epg", stream_id=canal, limit=6)
            except Exception:  # noqa: BLE001
                self.epg_cache[canal] = (time.time() + 300, None, None)
                return
            actual, siguiente = programa_actual((datos or {}).get("epg_listings") or [])
            self.epg_cache[canal] = (time.time() + 600, actual, siguiente)
            GLib.idle_add(al_llegar)

        self.epg_pool.submit(trabajo)

    # -------------------------------------------------------------- OSD
    def _zap_dimensiones(self):
        if not self.player or not self.player.running:
            return None
        dims = self.player.get("osd-dimensions")
        if isinstance(dims, dict) and dims.get("w") and dims.get("h"):
            return int(dims["w"]), int(dims["h"])
        # mpv aún no sabe el tamaño: se dibuja a 1080p y él lo escala.
        return (1920, 1080) if isinstance(dims, dict) else None

    def _zap_dibujar(self, ident, ass):
        dims = self._zap_dimensiones()
        if dims is None:
            return False
        self.player.osd(ident, ass(*dims), *dims)
        return True

    def _zap_quitar(self, ident):
        if self.player and self.player.running:
            self.player.osd_quitar(ident)

    def _zap_programar_cierre(self, ms):
        if getattr(self, "_zap_osd_timer", None):
            GLib.source_remove(self._zap_osd_timer)
        self._zap_osd_timer = GLib.timeout_add(ms, self._zap_cerrar_osd)

    def _zap_cerrar_osd(self):
        self._zap_osd_timer = None
        self._zap_panel = None
        self._zap_quitar(OSD_PLACA)
        return False

    def _zap_placa(self, intentos=6):
        """Placa de canal: número, nombre, ahora con barra, después."""
        ctx = self._player_ctx
        if not ctx or ctx.get("kind") != "live" or getattr(self, "_zap_panel", None) is not None:
            return False
        row = ctx["row"]
        actual, siguiente = self._zap_epg(row)
        categoria = self._nombre_cat(row)
        dibujado = self._zap_dibujar(
            OSD_PLACA, lambda w, h: placa_osd.placa_canal(w, h, row, actual, siguiente,
                                                         categoria))
        if not dibujado and intentos > 0:
            # mpv aún no conoce el tamaño de su ventana: se reintenta.
            GLib.timeout_add(400, self._zap_placa, intentos - 1)
            return False
        self._zap_programar_cierre(PLACA_MS)
        if actual is None:
            def refrescar(k=clave("live", row)):
                c = self._player_ctx
                if (c and clave("live", c["row"]) == k and getattr(self, "_zap_osd_timer", None)
                        and getattr(self, "_zap_panel", None) is None):
                    self._zap_placa()
                return False
            self._zap_pedir_epg(row, refrescar)
        return False

    def _zap_dibujar_panel(self):
        lista = self._zap_canales()
        indice = self._zap_panel or 0
        epg = {}
        for i in range(max(0, indice - 4), min(len(lista), indice + 5)):
            r = lista[i]
            actual, _ = self._zap_epg(r)
            if actual:
                epg[r.get("stream_id")] = actual
            else:
                self._zap_pedir_epg(r, lambda: (self._zap_panel is not None
                                                and self._zap_dibujar_panel(), False)[1])
        cat = self.state.get("envivo_cat", "all")
        titulo = "Canales"
        if cat == "mis":
            titulo = "Mis canales"
        elif cat != "all" and cat in self.groups.get("live", {}):
            titulo = f"Canales  ·  {limpiar_categoria(self.groups['live'][cat])}"
        self._zap_dibujar(OSD_PLACA, lambda w, h: placa_osd.panel_canales(
            w, h, lista, indice, epg, titulo))
        self._zap_programar_cierre(PANEL_MS)

    def _zap_abrir_panel(self):
        lista = self._zap_canales()
        if not lista:
            return
        indice = self._zap_indice(lista, self._player_ctx["row"])
        self._zap_panel = indice if indice is not None else 0
        self._zap_dibujar_panel()

    # -------------------------------------------------------------- canales
    def _zap_mover(self, delta):
        lista = self._zap_canales()
        if not lista:
            return
        indice = self._zap_indice(lista, self._player_ctx["row"])
        if indice is None:
            indice = -1 if delta > 0 else 0
        self._zapear(lista[(indice + delta) % len(lista)])

    def _zapear(self, row, inmediato=False):
        ctx = self._player_ctx
        if not ctx or ctx.get("kind") != "live":
            return
        try:
            url = self._url_reproduccion("live", row)
        except ValueError as error:
            self._notificar(str(error), "error")
            return
        anterior = ctx["row"]
        if clave("live", anterior) != clave("live", row):
            self._zap_previo = anterior
        ctx["row"] = row
        self._player_titulo = self._titulo_reproductor("live", row, None)
        self._player_titulo_widget.set_text(self._player_titulo)
        try:
            self.set_title(self._player_titulo)
        except Exception:  # noqa: BLE001
            pass
        self._player_url = url
        self._recordar_canal(row)
        self._zap_panel = None
        if not self.player or not self.player.running:
            # El canal anterior falló y mpv se cerró: se arranca de nuevo.
            self._reproducir("live", row, volver=ctx.get("volver"))
            return
        self._zap_placa()
        if getattr(self, "_zap_carga_timer", None):
            GLib.source_remove(self._zap_carga_timer)
            self._zap_carga_timer = None
        if inmediato:
            self._zap_cargar(url)
        else:
            self._zap_carga_timer = GLib.timeout_add(CARGA_MS, self._zap_cargar, url)

    def _zap_cargar(self, url):
        self._zap_carga_timer = None
        if self.player and self.player.running and url == self._player_url:
            self._player_sub_widget.set_text("Cargando…")
            self.player.cargar(url)
        return False

    def _zap_numero(self, texto):
        self._zap_num = texto[:4]
        if getattr(self, "_zap_num_timer", None):
            GLib.source_remove(self._zap_num_timer)
            self._zap_num_timer = None
        if not self._zap_num:
            self._zap_quitar(OSD_NUMERO)
            return
        self._indice_live()
        row = self._live_por_num.get(int(self._zap_num))
        nombre = row.get("name") if row else None
        self._zap_dibujar(OSD_NUMERO, lambda w, h: placa_osd.marcador_numero(
            w, h, self._zap_num, nombre))
        self._zap_num_timer = GLib.timeout_add(NUMERO_MS, self._zap_sintonizar_numero)

    def _zap_sintonizar_numero(self):
        numero = self._zap_num
        self._zap_num_timer = None
        self._zap_num = ""
        self._zap_quitar(OSD_NUMERO)
        if not numero:
            return False
        self._indice_live()
        row = self._live_por_num.get(int(numero))
        if row is None:
            self._notificar(f"No hay canal {numero} en tu lista", "error")
            return False
        self._zapear(row, inmediato=True)
        return False

    # -------------------------------------------------------------- teclado
    def _tecla_zapping(self, evento):
        """Devuelve True si la tecla era del zapping; None si no le toca."""
        k = evento.keyval
        numero = digito(k)
        if numero is not None:
            self._zap_numero(self._zap_num + numero)
            return True
        enter = k in (Gdk.KEY_Return, Gdk.KEY_KP_Enter)
        if self._zap_num:
            if enter:
                if self._zap_num_timer:
                    GLib.source_remove(self._zap_num_timer)
                self._zap_sintonizar_numero()
                return True
            if k == Gdk.KEY_BackSpace:
                self._zap_numero(self._zap_num[:-1])
                return True
            if k == Gdk.KEY_Escape:
                self._zap_numero("")
                return True
        if self._zap_panel is not None:
            lista = self._zap_canales()
            if k in (Gdk.KEY_Up, Gdk.KEY_Down, Gdk.KEY_Page_Up, Gdk.KEY_Page_Down) and lista:
                paso = {Gdk.KEY_Up: -1, Gdk.KEY_Down: 1, Gdk.KEY_Page_Up: -7,
                        Gdk.KEY_Page_Down: 7}[k]
                self._zap_panel = max(0, min(len(lista) - 1, self._zap_panel + paso))
                self._zap_dibujar_panel()
                return True
            if enter and lista:
                row = lista[self._zap_panel]
                self._zap_panel = None
                self._zapear(row, inmediato=True)
                return True
            if k in (Gdk.KEY_Escape, Gdk.KEY_BackSpace):
                self._zap_cerrar_osd()
                return True
        if k in (Gdk.KEY_Up, Gdk.KEY_Page_Up):
            self._zap_mover(-1)
            return True
        if k in (Gdk.KEY_Down, Gdk.KEY_Page_Down):
            self._zap_mover(1)
            return True
        if enter:
            self._zap_abrir_panel()
            return True
        if k == Gdk.KEY_BackSpace:
            previo = getattr(self, "_zap_previo", None)
            if previo is not None:
                self._zapear(previo, inmediato=True)
            return True
        if k in (Gdk.KEY_i, Gdk.KEY_I):
            self._zap_panel = None
            self._zap_placa()
            return True
        return None
