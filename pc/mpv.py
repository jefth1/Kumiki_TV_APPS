"""Control de mpv: incrustado en la ventana de la app, con IPC JSON y parada limpia."""
import json
import re
import os
import shutil
import socket
import subprocess
import tempfile
import threading
import time
import uuid
from pathlib import Path
from comun import APP, ROOT

WINDOWS = os.name == "nt"
if WINDOWS:
    import sistema_windows


class MpvError(Exception):
    pass


def buscar_mpv():
    """El mpv que viene con la app (instalador de Windows) o el del sistema."""
    if WINDOWS:
        for local in (ROOT / "mpv" / "mpv.exe", ROOT / "mpv.exe"):
            if local.exists():
                return str(local)
    return shutil.which("mpv")


class MpvPlayer:
    def __init__(self, wid=None, volume=100):
        self.wid = wid
        self.volume = max(0, min(130, int(volume or 100)))
        self.proc = None
        self.temp = None
        self.socket_path = None
        self.embedded = wid is not None
        self._lock = threading.Lock()
        self._conexion = None
        self._lector = None
        self._request_id = 0

    @property
    def running(self):
        return self.proc is not None and self.proc.poll() is None

    @property
    def returncode(self):
        return None if self.proc is None else self.proc.returncode

    def start(self, url, start=0, title=APP, live=False, audio=None, subs=None):
        self.stop()
        mpv = buscar_mpv()
        if not mpv:
            raise MpvError("mpv no está instalado. Instálalo para reproducir el contenido.")
        self.temp = Path(tempfile.mkdtemp(prefix="kumikitv-"))
        os.chmod(self.temp, 0o700)
        # Windows no tiene sockets de archivo: mpv abre ahí una tubería con nombre.
        self.socket_path = (rf"\\.\pipe\kumikitv-{uuid.uuid4().hex}" if WINDOWS
                            else self.temp / "player")
        args = [
            mpv, "--no-config", "--no-terminal", "--no-input-default-bindings",
            "--no-osc", "--no-osd-bar", "--force-window=yes",
            "--keep-open=no", "--idle=no", f"--volume={self.volume}",
            "--hwdec=auto-safe", "--cache=yes", "--ytdl=no",
            "--demuxer-max-bytes=64MiB", "--demuxer-readahead-secs=20",
            "--network-timeout=20", f"--user-agent={APP}/1.0",
            f"--title={title}",
            f"--input-ipc-server={self.socket_path}",
            # La placa de canal (OSD) usa las mismas fuentes que la interfaz.
            f"--osd-fonts-dir={ROOT / 'fuentes'}",
            # Bitácora privada para explicar por qué falló un canal.
            f"--log-file={self.temp / 'mpv.log'}",
        ]
        # El idioma que se eligió la última vez, si este video lo trae.
        if audio and audio != "no":
            args.append(f"--alang={audio}")
        if subs == "no":
            args.append("--sid=no")
        elif subs:
            args.append(f"--slang={subs}")
        if live:
            args.extend(["--cache-secs=3", "--cache-pause=no"])
        env = None
        if self.wid is not None:
            args.append(f"--wid={int(self.wid)}")
            # mpv no captura ratón ni teclado ni toca el cursor: los eventos
            # llegan a la interfaz, que muestra/oculta controles y cursor.
            args.extend(["--input-cursor=no", "--input-vo-keyboard=no",
                         "--cursor-autohide=no"])
            if os.name == "posix":
                # En una sesión Wayland mpv prefiere su backend Wayland, que
                # ignora --wid y abre una ventana aparte: el vídeo se ve fuera
                # del reproductor y en pantalla completa queda en negro.
                # Se fuerza X11 (XWayland), igual que la interfaz GTK.
                env = dict(os.environ)
                env.pop("WAYLAND_DISPLAY", None)
                env.pop("WAYLAND_SOCKET", None)
                args.append("--gpu-context=x11egl,x11vk,x11")
        if start and start > 0:
            args.append(f"--start={max(0, float(start)):.1f}")
        self.proc = subprocess.Popen(
            args + ["--playlist=-"],
            stdin=subprocess.PIPE, stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL, env=env,
            creationflags=subprocess.CREATE_NO_WINDOW if WINDOWS else 0,
        )
        try:
            self.proc.stdin.write((url + "\n").encode("utf-8"))
            self.proc.stdin.close()
        except (OSError, ValueError) as error:
            self.stop()
            raise MpvError("No se pudo enviar el contenido al reproductor.") from error
        # Espera breve a que mpv cree el socket; no bloquea la interfaz más de 1 s.
        limite = time.time() + 1.0
        while time.time() < limite and self.running:
            if self._canal_listo():
                return
            time.sleep(0.04)
        if not self.running and self.returncode not in (None, 0):
            codigo = self.returncode
            self.stop()
            raise MpvError(f"mpv terminó con el código {codigo}.")

    def _canal_listo(self):
        if not self.socket_path:
            return False
        if WINDOWS:
            return sistema_windows.tuberia_lista(self.socket_path)
        return self.socket_path.exists()

    def _conectar(self):
        """Una sola conexión mientras vive mpv: al cerrarla, mpv borra lo que se
        dibujó por ella (la placa del canal y la lista de canales)."""
        if self._conexion is not None:
            return self._conexion
        if not self._canal_listo():
            return None
        try:
            if WINDOWS:
                sock = sistema_windows.Tuberia(self.socket_path)
            else:
                sock = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
                sock.settimeout(0.45)
                sock.connect(str(self.socket_path))
            self._conexion, self._lector = sock, sock.makefile("rb")
            # Los eventos no se usan y se acumularían sin que nadie los lea.
            sock.sendall(b'{"command": ["disable_event", "all"]}\n')
            return sock
        except OSError:
            self._desconectar()
            return None

    def _desconectar(self):
        if self._conexion is not None:
            self._lector.close()
            self._conexion.close()
        self._conexion = self._lector = None

    def batch(self, comandos):
        """Ejecuta varios comandos en una sola conexión y devuelve sus datos en orden."""
        if not self.running or not comandos:
            return [None] * len(comandos)
        with self._lock:
            sock = self._conectar()
            if sock is None:
                return [None] * len(comandos)
            respuestas = {}
            try:
                for comando in comandos:
                    self._request_id += 1
                    rid = self._request_id
                    carga = {"command": (comando if isinstance(comando, dict)
                                         else list(comando)), "request_id": rid}
                    sock.sendall((json.dumps(carga) + "\n").encode("utf-8"))
                    respuestas[rid] = None
                pendientes = set(respuestas)
                while pendientes:
                    linea = self._lector.readline()
                    if not linea:
                        self._desconectar()
                        break
                    try:
                        mensaje = json.loads(linea)
                    except ValueError:
                        continue
                    rid = mensaje.get("request_id")
                    if rid in pendientes:
                        pendientes.discard(rid)
                        respuestas[rid] = (mensaje.get("data")
                                           if mensaje.get("error") == "success"
                                           else None)
            except (OSError, ValueError):
                # Una respuesta a medias desordenaría las siguientes.
                self._desconectar()
            return [respuestas.get(rid) for rid in list(respuestas)]

    def command(self, *args):
        return self.batch([args])[0]

    def get(self, propiedad):
        return self.command("get_property", propiedad)

    def set(self, propiedad, valor):
        return self.command("set_property", propiedad, valor)

    def seek(self, segundos, modo="relative"):
        return self.command("seek", segundos, modo)

    def position(self):
        datos = self.batch([
            ("get_property", "time-pos"),
            ("get_property", "duration"),
            ("get_property", "percent-pos"),
        ])
        pos, dur, pct = datos
        return pos, dur, pct

    def cargar(self, url):
        """Cambia de canal sin cerrar mpv (zapping)."""
        return self.command("loadfile", url, "replace")

    def osd(self, ident, ass, ancho, alto):
        """Dibuja eventos ASS sobre el video (la única capa posible sobre mpv)."""
        return self.batch([{"name": "osd-overlay", "id": int(ident), "format": "ass-events",
                            "data": ass, "res_x": int(ancho), "res_y": int(alto),
                            "z": 10}])[0]

    def osd_quitar(self, ident):
        return self.batch([{"name": "osd-overlay", "id": int(ident), "format": "none",
                            "data": ""}])[0]

    def causa(self):
        """Lee la bitácora de mpv y explica en palabras llanas por qué falló."""
        if not self.temp:
            return None
        try:
            texto = (self.temp / "mpv.log").read_text(encoding="utf-8", errors="replace")
        except OSError:
            return None
        # Solo las líneas de error: el resto de la bitácora repite las opciones
        # (p. ej. «network-timeout») y daría falsos positivos.
        texto = "\n".join(linea for linea in texto[-120000:].splitlines()
                          if "][e][" in linea or "][f][" in linea)
        codigos = re.findall(r"HTTP error (\d{3})", texto)
        if codigos:
            codigo = int(codigos[-1])
            if codigo in (401, 403):
                return (f"El servidor del proveedor rechazó este canal (error {codigo}). "
                        "Puede que tu plan no lo incluya o que la cuenta esté en uso en otro equipo.")
            if codigo == 404:
                return "Este canal ya no existe en el servidor del proveedor (error 404)."
            if codigo == 509 or codigo == 429:
                return (f"El proveedor limitó las conexiones de tu cuenta (error {codigo}). "
                        "Cierra la app en otros equipos y vuelve a intentar.")
            if codigo >= 500:
                return (f"El servidor del proveedor falló (error {codigo}). "
                        "Suele arreglarse solo en unos minutos.")
            return f"El servidor del proveedor respondió con el error {codigo}."
        bajo = texto.lower()
        if "timed out" in bajo or "timeout was reached" in bajo:
            return ("El canal no respondió a tiempo. Puede estar caído o tu internet va lento.")
        if any(frase in bajo for frase in ("could not connect", "connection refused",
                                           "resolve host", "failed to resolve",
                                           "name or service")):
            return "No pudimos conectar con el servidor del proveedor. Revisa tu internet."
        if "failed to recognize file format" in bajo or "no video or audio" in bajo:
            return "El canal no está transmitiendo en este momento."
        return None

    def tracks(self):
        pistas = self.get("track-list")
        return pistas if isinstance(pistas, list) else []

    def stop(self):
        proc = self.proc
        self.proc = None
        if proc is not None:
            try:
                if proc.poll() is None:
                    try:
                        self._request_id += 1
                        sock = self._conectar()
                        if sock:
                            sock.sendall((json.dumps({
                                "command": ["quit"],
                                "request_id": self._request_id,
                            }) + "\n").encode("utf-8"))
                    except OSError:
                        pass
                    try:
                        proc.wait(timeout=0.6)
                    except subprocess.TimeoutExpired:
                        proc.terminate()
                        try:
                            proc.wait(timeout=0.8)
                        except subprocess.TimeoutExpired:
                            proc.kill()
                            proc.wait()
            except OSError:
                pass
        self._desconectar()
        if self.temp:
            shutil.rmtree(self.temp, ignore_errors=True)
        self.temp = None
        self.socket_path = None
