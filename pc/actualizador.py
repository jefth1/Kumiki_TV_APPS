"""Aviso de versión nueva: la busca, la descarga comprobada y abre el instalador.

Lo describe `pc/version.json` en la rama main. En Windows, la app instalada se
actualiza sola al pulsar «Actualizar»; en Linux el botón abre la página de descarga.
"""
from pathlib import Path
from threading import Thread
from urllib.parse import urlsplit
import hashlib
import json
import os
import subprocess
import sys

import requests
from gi.repository import Gtk, Gdk, Gio, GLib

from comun import APP, CODIGO, VERSION, VERSIONES, carpeta_app
from componentes import actualizar_boton, boton, caja, etiqueta, meter

CADA_SEGUNDOS = 3 * 3600
MAXIMO_AVISO = 64 * 1024
CABECERAS = {"User-Agent": f"{APP}/{VERSION}"}
# Solo la app instalada en Windows puede reemplazarse a sí misma.
INSTALABLE = os.name == "nt" and getattr(sys, "frozen", False)


# ---------------------------------------------------------------- sin interfaz
def consultar(origen, instalada=CODIGO):
    """Datos de la versión nueva, o None si la instalada ya es la más reciente."""
    with requests.get(origen, timeout=(8, 15), stream=True, headers=CABECERAS) as respuesta:
        respuesta.raise_for_status()
        texto = respuesta.raw.read(MAXIMO_AVISO + 1, decode_content=True)
    if len(texto) > MAXIMO_AVISO:
        raise ValueError("El aviso es demasiado largo")
    datos = json.loads(texto)
    version = {
        "codigo": int(datos["codigo"]), "nombre": str(datos["nombre"]),
        "novedades": [str(n) for n in datos.get("novedades") or []],
        "archivo": str(datos["archivo"]), "pagina": str(datos.get("pagina") or ""),
        "sha256": str(datos["sha256"]).lower(), "tamano": int(datos["tamano"]),
    }
    if version["codigo"] <= instalada:
        return None
    if urlsplit(version["archivo"]).scheme != "https":
        raise ValueError("La descarga no va protegida")
    return version


def destino(carpeta, version):
    return Path(carpeta) / f"{APP}-{version['codigo']}.exe"


def comprobada(carpeta, version):
    """El instalador está completo y es exactamente el publicado."""
    try:
        with destino(carpeta, version).open("rb") as archivo:
            return hashlib.file_digest(archivo, "sha256").hexdigest() == version["sha256"]
    except OSError:
        return False


def bajar(carpeta, version, al_avanzar=lambda _p: None):
    final = destino(carpeta, version)
    parte = final.with_suffix(".parte")
    final.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    total = 0
    try:
        with requests.get(version["archivo"], timeout=(10, 30), stream=True,
                          headers=CABECERAS) as respuesta:
            respuesta.raise_for_status()
            with parte.open("wb") as salida:
                for trozo in respuesta.iter_content(256 * 1024):
                    total += len(trozo)
                    if total > version["tamano"]:
                        raise ValueError("El archivo es más grande de lo anunciado")
                    salida.write(trozo)
                    al_avanzar(total / version["tamano"])
        parte.replace(final)
        if not comprobada(carpeta, version):
            final.unlink()
            raise ValueError("El archivo llegó dañado")
    finally:
        parte.unlink(missing_ok=True)


def limpiar(carpeta, conservar=None):
    """Borra instaladores de versiones que ya no hacen falta."""
    for archivo in Path(carpeta).glob(f"{APP}-*"):
        if conservar is None or archivo != destino(carpeta, conservar):
            try:
                archivo.unlink()
            except OSError:
                pass


def instalar(carpeta, version):
    # El instalador reemplaza la app y la vuelve a abrir (ver kumikitv.iss).
    # Con esta variable, la app nueva no hereda el entorno de la que se cierra.
    subprocess.Popen(
        [str(destino(carpeta, version)), "/SILENT", "/SP-", "/CURRENTUSER", "/reabrir=1"],
        env=dict(os.environ, PYINSTALLER_RESET_ENVIRONMENT="1"))


# ---------------------------------------------------------------- interfaz
class ActualizadorMixin:
    """Estados: pendiente → descargando → lista; o fallo, y se puede reintentar."""

    def _construir_aviso(self):
        self._version_nueva = None
        self._version_estado = "pendiente"
        self._version_pedida = False
        self._version_pospuesta = False
        self._version_buscando = False
        self._version_carpeta = carpeta_app(GLib.get_user_data_dir()) / "actualizacion"
        barra = caja(False, 12, "aviso-version")
        textos = caja(True, 2)
        self._aviso_titulo = etiqueta(textos, "", "section-sm")
        self._aviso_texto = etiqueta(textos, "", "muted")
        meter(barra, textos, True)
        self._aviso_despues = boton(barra, "Ahora no", self._posponer_version, "ghost")
        self._aviso_boton = boton(barra, "Actualizar", self._actualizar_app, "primary",
                                  recortar=False)
        for widget in (textos, self._aviso_despues, self._aviso_boton):
            widget.set_valign(Gtk.Align.CENTER)
            widget.show_all()
        barra.set_no_show_all(True)
        self._aviso = barra
        return barra

    def _vigilar_versiones(self):
        self._buscar_version()
        GLib.timeout_add_seconds(CADA_SEGUNDOS, lambda: (self._buscar_version(), True)[1])

    def _buscar_version(self, a_mano=False):
        if self._version_buscando:
            return
        self._version_buscando = True
        if a_mano:
            self._notificar("Buscando una versión nueva…", "info")
        origen = os.getenv("KUMIKITV_VERSIONES") or VERSIONES

        def trabajo():
            try:
                version = consultar(origen)
            except Exception:  # noqa: BLE001
                # Sin internet no se molesta a nadie: se pregunta la próxima vez.
                GLib.idle_add(self._version_revisada, None, False, a_mano)
                return
            limpiar(self._version_carpeta, version)
            lista = bool(version) and comprobada(self._version_carpeta, version)
            GLib.idle_add(self._version_revisada, version, True, a_mano, lista)

        Thread(target=trabajo, daemon=True).start()

    def _version_revisada(self, version, bien, a_mano, lista=False):
        self._version_buscando = False
        if a_mano:
            if not bien:
                self._notificar("No se pudo buscar. Revisa tu internet.", "error")
            elif version is None:
                self._notificar("Ya tienes la versión más nueva", "check")
            self._version_pospuesta = False
        actual = self._version_nueva
        if bien and (version or {}).get("codigo") != (actual or {}).get("codigo"):
            self._version_nueva = version
            self._version_estado = "lista" if lista else "pendiente"
            self._version_pedida = False
            self._version_pospuesta = False
            if version and INSTALABLE and not lista and not self._red_medida():
                self._bajar_version()
        self._mostrar_aviso()
        return False

    @staticmethod
    def _red_medida():
        """Con internet del celular se espera a que la persona lo pida."""
        try:
            return Gio.NetworkMonitor.get_default().get_network_metered()
        except Exception:  # noqa: BLE001
            return False

    def _mostrar_aviso(self):
        version = self._version_nueva
        visible = bool(version) and not self._version_pospuesta and not self._en_reproductor
        self._aviso.set_visible(visible)
        if not visible:
            return
        fallo = self._version_estado == "fallo"
        espera = self._version_pedida and self._version_estado == "descargando"
        self._aviso_titulo.set_text(f"Hay una versión nueva: {APP} {version['nombre']}")
        self._aviso_texto.set_text(
            "No se pudo descargar. Revisa tu internet." if fallo
            else "Se está descargando. La app se cierra y se abre sola al terminar." if espera
            else " ".join(version["novedades"]))
        if not espera:
            actualizar_boton(self._aviso_boton, "Ver descarga" if not INSTALABLE
                             else "Reintentar" if fallo else "Actualizar")
        self._aviso_boton.set_sensitive(not espera)

    def _posponer_version(self):
        self._version_pospuesta = True
        self._mostrar_aviso()

    def _actualizar_app(self):
        version = self._version_nueva
        if not INSTALABLE:
            Gtk.show_uri_on_window(self, version["pagina"] or version["archivo"],
                                   Gdk.CURRENT_TIME)
            return
        self._version_pedida = True
        if self._version_estado == "lista":
            self._instalar_version()
        elif self._version_estado != "descargando":
            self._bajar_version()
        self._mostrar_aviso()

    def _bajar_version(self):
        version = self._version_nueva
        self._version_estado = "descargando"
        ultimo = [-1]

        def avance(parte):
            ciento = min(100, int(parte * 100))
            if ciento != ultimo[0]:
                ultimo[0] = ciento
                GLib.idle_add(self._version_avance, version, ciento)

        def trabajo():
            try:
                bajar(self._version_carpeta, version, avance)
                estado = "lista"
            except Exception:  # noqa: BLE001
                estado = "fallo"
            GLib.idle_add(self._version_bajada, version, estado)

        Thread(target=trabajo, daemon=True).start()

    def _version_avance(self, version, ciento):
        if version is self._version_nueva and self._version_pedida:
            actualizar_boton(self._aviso_boton, f"Descargando {ciento} %")
        return False

    def _version_bajada(self, version, estado):
        if version is not self._version_nueva:
            return False
        self._version_estado = estado
        # Si mientras tanto empezó a ver algo, no se le interrumpe.
        if estado == "lista" and self._version_pedida and not self._en_reproductor:
            self._instalar_version()
        else:
            self._version_pedida = False
        self._mostrar_aviso()
        return False

    def _instalar_version(self):
        self._version_pedida = False
        try:
            if not comprobada(self._version_carpeta, self._version_nueva):
                raise OSError("El instalador cambió o ya no está")
            instalar(self._version_carpeta, self._version_nueva)
        except OSError:
            self._version_estado = "fallo"
            return
        self.destroy()
