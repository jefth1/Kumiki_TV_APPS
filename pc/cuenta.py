"""Acceso y cuenta: entrar, ver cuánto queda del servicio y los ajustes de la app."""
from datetime import datetime

from gi.repository import Gtk

from armazon import FondoCompleto
from componentes import (actualizar_boton, boton, caja, campo, check, clases, entera, etiqueta,
                         meter, separador)
from comun import VERSION
from medidas import e

MESES = ("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre",
         "octubre", "noviembre", "diciembre")
ESTADOS = {"active": "Activa", "1": "Activa", "trial": "De prueba", "expired": "Vencida",
           "disabled": "Desactivada", "banned": "Bloqueada"}


def fecha(marca, con_hora=False):
    try:
        momento = datetime.fromtimestamp(int(marca)).astimezone()
        if int(marca) <= 0:
            return None
    except (TypeError, ValueError, OverflowError, OSError):
        return None
    texto = f"{momento.day} de {MESES[momento.month - 1]} de {momento.year}"
    return f"{texto}, {momento:%H:%M}" if con_hora else texto


def vigencia(info):
    """(número grande, título, detalle, tono) de lo que le queda a la cuenta."""
    vence = fecha(info.get("exp_date"))
    if vence is None:
        return "", "Sin fecha de vencimiento", "Tu cuenta no indica cuándo vence.", "lila"
    final = datetime.fromtimestamp(int(info["exp_date"])).astimezone()
    hoy = datetime.now().astimezone()
    dias = (final.date() - hoy.date()).days
    if final <= hoy:
        return ("", "Tu cuenta ya venció",
                f"Venció el {vence}. Escribe a quien te la activó para renovarla.", "error-text")
    tono = "warning-text" if dias <= 5 else "lila"
    if dias <= 0:
        return "", "Vence hoy", "Escribe a quien te la activó para renovarla.", tono
    return str(dias), "día restante" if dias == 1 else "días restantes", f"Hasta el {vence}", tono


class CuentaMixin:
    def account(self, error=None):
        self.tab_actual = "Mi cuenta"
        self._actualizar_nav("Mi cuenta")
        if self.api:
            self._vista_cuenta()
        else:
            self._vista_acceso(error)

    # ------------------------------------------------------------------ acceso
    def _vista_acceso(self, error=None):
        if self._bienvenida and self._bienvenida["fase"] != "fin":
            self._cambio = "telon"
        raiz = self._pagina_sin_scroll()
        self.escenario.fondo = FondoCompleto(self)
        scroll = Gtk.ScrolledWindow()
        scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)
        panel = clases(caja(True, 8), "acceso")
        panel.set_size_request(e(456), -1)
        panel.set_halign(Gtk.Align.START)
        panel.set_valign(Gtk.Align.CENTER)
        panel.set_margin_start(e(72))
        panel.set_margin_top(e(16))
        panel.set_margin_bottom(e(24))

        etiqueta(panel, "Entra a kumikiTV", "titulo-panel")
        etiqueta(panel, "Escribe los datos que te dieron al activar tu cuenta.", "muted", wrap=True,
                 max_chars=40).set_margin_bottom(e(10))
        self._campo_servidor = campo(panel, "Servidor", "https://servidor:puerto",
                                     proposito=Gtk.InputPurpose.URL)
        self._campo_usuario = campo(panel, "Usuario")
        self._campo_clave = campo(panel, "Contraseña", password=True,
                                  proposito=Gtk.InputPurpose.PASSWORD)
        for widget in (self._campo_servidor, self._campo_usuario):
            widget.set_margin_bottom(e(6))
        self._campo_servidor.connect("activate", lambda _w: self._campo_usuario.grab_focus())
        self._campo_usuario.connect("activate", lambda _w: self._campo_clave.grab_focus())
        self._campo_clave.connect("activate", lambda _w: self._login_enviar())
        self._recordar = check(panel, "Recordar mi cuenta en esta computadora", True)
        self._recordar.set_margin_top(e(10))

        self._login_error = etiqueta(panel, "", "error-text", wrap=True, max_chars=44)
        self._login_error.set_no_show_all(True)
        self._login_error.set_margin_top(e(6))
        self._login_boton = boton(panel, "Entrar", self._login_enviar, "primary grande",
                                  recortar=False)
        self._login_boton.set_margin_top(e(12))
        if self._hypnotix_disponible():
            boton(panel, "Usar mi cuenta de Hypnotix", self._login_hypnotix, "ghost")
        scroll.add(panel)
        meter(raiz, scroll, True)
        if error:
            self._mostrar_error_login(error)
        self.show_all()

    @staticmethod
    def _hypnotix_disponible():
        try:
            from gi.repository import Gio
            origen = Gio.SettingsSchemaSource.get_default()
            return bool(origen and origen.lookup("org.x.hypnotix", True))
        except Exception:  # noqa: BLE001
            return False

    def _login_enviar(self):
        if self._conectando:
            return
        campos = ((self._campo_servidor, "la dirección del servidor"),
                  (self._campo_usuario, "tu usuario"), (self._campo_clave, "tu contraseña"))
        for widget, nombre in campos:
            if not widget.get_text().strip():
                self._mostrar_error_login(f"Escribe {nombre}.")
                widget.grab_focus()
                return
        self._login_error.hide()
        self._conectar(self._campo_servidor.get_text().strip(),
                       self._campo_usuario.get_text().strip(), self._campo_clave.get_text(),
                       recordar=self._recordar.get_active())

    def _login_hypnotix(self):
        if self._conectando:
            return
        from servicio import cuenta_hypnotix
        self._cargando_login(True)
        self._hilo(cuenta_hypnotix,
                   lambda c: self._conectar(*c, recordar=self._recordar.get_active()),
                   self._mostrar_error_login)

    def _cargando_login(self, activo):
        for widget in (self._login_boton, self._campo_servidor, self._campo_usuario,
                       self._campo_clave):
            widget.set_sensitive(not activo)
        actualizar_boton(self._login_boton, "Entrando…" if activo else "Entrar")

    def _mostrar_error_login(self, mensaje):
        self._cargando_login(False)
        self._login_error.set_text(str(mensaje))
        self._login_error.show()

    # ------------------------------------------------------------------ cuenta
    def _vista_cuenta(self):
        info = self.info or {}
        pagina = self._pagina("Tu cuenta", self.api.usuario)
        columnas = Gtk.Grid(column_spacing=e(18), row_spacing=e(18), column_homogeneous=True)
        meter(pagina, columnas)

        # Lo que más importa: cuánto queda.
        vence = clases(caja(False, 22), "panel vigencia")
        numero, titulo, detalle, tono = vigencia(info)
        if numero:
            entera(etiqueta(vence, numero, f"dias {tono}"))
        textos = caja(True, 4)
        textos.set_valign(Gtk.Align.CENTER)
        etiqueta(textos, titulo, "seccion" if numero else f"seccion {tono}")
        etiqueta(textos, detalle, "muted", wrap=True, max_chars=44)
        meter(vence, textos, True)
        estado = str(info.get("status") or "").lower()
        nombre = ESTADOS.get(estado, "")
        if nombre:
            pastilla = entera(etiqueta(vence, nombre, "activa-pastilla"
                                       if nombre in ("Activa", "De prueba") else "aviso-pastilla"))
            pastilla.set_valign(Gtk.Align.CENTER)
        columnas.attach(vence, 0, 0, 2, 1)

        servicio = self._panel("Servicio")
        maximo = info.get("max_connections")
        if maximo and str(maximo) != "0":
            self._dato(servicio, "Pantallas al mismo tiempo",
                       f"{info.get('active_cons') or 0} de {maximo} en uso")
        con_hora = fecha(info.get("exp_date"), con_hora=True)
        if con_hora:
            self._dato(servicio, "Vencimiento", con_hora)
        creada = fecha(info.get("created_at"))
        if creada:
            self._dato(servicio, "Cuenta activada", creada)
        self._dato(servicio, "Servidor", self.api.host)
        for tipo, texto in (("live", "Canales"), ("movie", "Películas"), ("series", "Series")):
            self._dato(servicio, texto, f"{len(self.rows.get(tipo) or []):,}")
        acciones = caja(False, 10)
        acciones.set_margin_top(e(16))
        boton(acciones, "Actualizar cuenta", self._actualizar_cuenta, "tonal",
              icono_nombre="reiniciar", recortar=False)
        boton(acciones, "Actualizar catálogo", self._recargar_catalogo, "tonal",
              icono_nombre="cine", recortar=False)
        meter(servicio, acciones)
        columnas.attach(servicio, 0, 1, 1, 1)

        app = self._panel("Aplicación")
        self._dato(app, "Versión", VERSION)
        self._dato(app, "En Mi lista", f"{sum(not k.startswith('live:') for k in self.state['favoritos']):,}")
        self._dato(app, "A medias", f"{len(self._continuar()):,}")
        self._dato(app, "Volumen", f"{self.state.get('volumen', 100)} %")
        for texto, dibujo, accion, clase in (
                ("Buscar actualizaciones", "reiniciar", lambda: self._buscar_version(a_mano=True), ""),
                ("Atajos del teclado", "teclado", self._mostrar_atajos, ""),
                ("Borrar lo que está a medias", "quitar", self._borrar_progreso, ""),
                ("Cerrar sesión", "salir", self._cerrar_sesion, "peligro")):
            b = boton(app, texto, accion, f"ghost opcion {clase}", icono_nombre=dibujo,
                      recortar=False)
            b.get_child().set_halign(Gtk.Align.START)
        columnas.attach(app, 1, 1, 1, 1)
        self.show_all()

    @staticmethod
    def _panel(titulo):
        panel = clases(caja(True, 0), "panel")
        etiqueta(panel, titulo, "nombre lila").set_margin_bottom(e(8))
        return panel

    @staticmethod
    def _dato(padre, nombre, valor):
        fila = caja(False, 16)
        fila.set_size_request(-1, e(42))
        etiqueta(fila, nombre, "muted")
        meter(fila, caja(), True)
        dato = etiqueta(fila, valor, "cuerpo", xalign=1)
        dato.set_selectable(False)
        meter(padre, fila)
        separador(padre)

    def _actualizar_cuenta(self):
        self._notificar("Actualizando tu cuenta…")

        def listo(info):
            self.info = info
            self._notificar("Cuenta actualizada", "check")
            self._refrescar_vista()

        self._hilo(self.api.cuenta, listo, lambda mensaje: self._notificar(mensaje, "error"))

    def _preguntar(self, titulo, texto, accion):
        dialogo = Gtk.Dialog(title="", transient_for=self, modal=True, resizable=False)
        cuerpo = caja(True, 10)
        for lado, px in (("start", 28), ("end", 28), ("top", 12), ("bottom", 24)):
            getattr(cuerpo, f"set_margin_{lado}")(e(px))
        etiqueta(cuerpo, titulo, "seccion")
        etiqueta(cuerpo, texto, "cuerpo", wrap=True, max_chars=46)
        dialogo.get_content_area().add(cuerpo)
        dialogo.add_button("Cancelar", Gtk.ResponseType.CANCEL)
        clases(dialogo.add_button(accion, Gtk.ResponseType.OK), "peligro")
        dialogo.set_default_response(Gtk.ResponseType.CANCEL)
        dialogo.show_all()
        si = dialogo.run() == Gtk.ResponseType.OK
        dialogo.destroy()
        return si

    def _cerrar_sesion(self):
        if not self._preguntar("¿Cerrar sesión?",
                               "Tendrás que volver a escribir los datos de tu cuenta. Tu lista y lo "
                               "que tienes a medias se conservan en esta computadora.",
                               "Cerrar sesión"):
            return
        import sesion
        sesion.borrar()
        self._cancelar_busqueda()
        self._poner_busqueda("")
        self.api = None
        self.info = {}
        self._olvidar_catalogo()
        self._lugares.clear()
        self._focos.clear()
        self.filtros.clear()
        self._actualizar_chrome()
        self.account()

    def _borrar_progreso(self):
        if self._preguntar("¿Borrar lo que está a medias?",
                           "Las películas y capítulos volverán a empezar desde el principio. Mi "
                           "lista se conserva. No se puede deshacer.", "Borrar"):
            self.state["progreso"] = {}
            self._guardar_estado()
            self._notificar("Listo, ya no hay nada a medias", "check")
            self._refrescar_vista()
