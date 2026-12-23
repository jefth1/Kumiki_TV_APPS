"""Recorre la app ya instalada en Windows y guarda capturas de cada paso.

Uso: recorrido_windows.py <kumikiTV.exe> <carpeta de videos> <carpeta de capturas>
Espera cert.pem y llave.pem en la carpeta actual.
"""
import ctypes
import json
import os
import subprocess
import sys
import time
from ctypes import wintypes
from pathlib import Path

from PIL import ImageChops, ImageGrab, ImageStat

AQUI = Path(__file__).resolve().parent
sys.path[:0] = [str(AQUI), str(AQUI.parent)]
import servidor_falso  # noqa: E402
import sesion  # noqa: E402

EXE, MEDIOS, SALIDA = Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3])
SALIDA.mkdir(exist_ok=True)
DATOS = Path(os.environ["LOCALAPPDATA"]) / "kumikitv"
user32 = ctypes.windll.user32
user32.SetProcessDPIAware()
fallos = []


def revisar(bien, texto):
    print(("  bien   " if bien else "  FALLA  ") + texto, flush=True)
    if not bien:
        fallos.append(texto)


def ventana_de(pid):
    """Ventana visible más grande del proceso."""
    halladas = []

    @ctypes.WINFUNCTYPE(wintypes.BOOL, wintypes.HWND, wintypes.LPARAM)
    def mirar(hwnd, _):
        dueno = wintypes.DWORD()
        user32.GetWindowThreadProcessId(hwnd, ctypes.byref(dueno))
        if dueno.value == pid and user32.IsWindowVisible(hwnd):
            r = wintypes.RECT()
            user32.GetWindowRect(hwnd, ctypes.byref(r))
            halladas.append(((r.right - r.left) * (r.bottom - r.top), hwnd,
                             (r.left, r.top, r.right, r.bottom)))
        return True

    user32.EnumWindows(mirar, 0)
    return max(halladas)[1:] if halladas else (None, None)


def tecla(codigo):
    user32.keybd_event(codigo, 0, 0, 0)
    time.sleep(0.05)
    user32.keybd_event(codigo, 0, 2, 0)


def procesos_mpv():
    lista = subprocess.run(["tasklist", "/fi", "imagename eq mpv.exe", "/fo", "csv", "/nh"],
                           capture_output=True, text=True).stdout
    return lista.count('"mpv.exe"')


def foto(nombre):
    imagen = ImageGrab.grab()
    imagen.save(SALIDA / f"{nombre}.png")
    return imagen


def centro(imagen, rect):
    """El tercio central de la ventana, donde va el video."""
    x0, y0, x1, y1 = rect
    ancho, alto = x1 - x0, y1 - y0
    return imagen.convert("RGB").crop((x0 + ancho // 3, y0 + alto // 3,
                                       x1 - ancho // 3, y1 - alto // 3))


class App:
    def __init__(self, vista=None, espera=9):
        env = dict(os.environ, REQUESTS_CA_BUNDLE=str(Path("cert.pem").resolve()))
        if vista:
            env["KUMIKITV_VIEW"] = vista
        self.proc = subprocess.Popen([str(EXE)], env=env)
        time.sleep(espera)
        self.hwnd, self.rect = ventana_de(self.proc.pid)
        revisar(self.proc.poll() is None and self.hwnd is not None,
                f"la app abre su ventana ({vista or 'inicio'}) {self.rect}")
        if self.hwnd:
            user32.SetForegroundWindow(self.hwnd)

    def __enter__(self):
        return self

    def __exit__(self, *_):
        if self.hwnd:
            user32.PostMessageW(self.hwnd, 0x0010, 0, 0)  # WM_CLOSE
        try:
            self.proc.wait(8)
            revisar(True, "la app cierra")
        except subprocess.TimeoutExpired:
            self.proc.kill()
            revisar(False, "la app cierra")
        time.sleep(1)
        revisar(procesos_mpv() == 0, "no queda mpv abierto")

    def actualizar(self):
        self.hwnd, self.rect = ventana_de(self.proc.pid)


def se_mueve(app, nombre):
    """El video avanza dentro de la ventana de la app."""
    antes = centro(foto(nombre), app.rect)
    time.sleep(1.2)
    despues = centro(ImageGrab.grab(), app.rect)
    cambio = sum(ImageStat.Stat(ImageChops.difference(antes, despues)).mean)
    color = max(ImageStat.Stat(antes.convert("HSV")).mean[1:2])
    revisar(cambio > 1 and color > 40,
            f"video en movimiento dentro de la app: {nombre} (cambio {cambio:.1f}, color {color:.0f})")


def main():
    pedidos = servidor_falso.iniciar(MEDIOS, "cert.pem", "llave.pem")

    print("Primer arranque, sin cuenta", flush=True)
    with App():
        foto("1-acceso")

    print("Sesión en el Administrador de credenciales", flush=True)
    cuenta = (servidor_falso.BASE, servidor_falso.USUARIO, servidor_falso.CLAVE)
    revisar(sesion.guardar(*cuenta), "guarda la sesión")
    revisar(sesion.cargar() == dict(zip(("servidor", "usuario", "clave"), cuenta)),
            "recupera la misma sesión")

    print("Inicio y catálogo", flush=True)
    with App():
        foto("2-inicio")
        revisar("/cartel.jpg" in pedidos, "entra sola con la sesión guardada y pide carátulas")
    with App("live"):
        foto("3-tv-en-vivo")
    with App("movie"):
        foto("4-peliculas")
    with App("detail:movie:1"):
        foto("5-ficha")

    print("Película (HEVC de 10 bits con E-AC-3)", flush=True)
    with App("play:movie:1", 14) as app:
        se_mueve(app, "6-pelicula")
        revisar(procesos_mpv() == 1, "un solo mpv")
        x0, y0, x1, y1 = app.rect
        user32.SetCursorPos((x0 + x1) // 2, (y0 + y1) // 2)
        time.sleep(0.3)
        user32.SetCursorPos((x0 + x1) // 2 + 40, (y0 + y1) // 2 + 20)
        time.sleep(0.8)
        foto("7-pelicula-controles")
        tecla(0x20)  # espacio: pausa
        time.sleep(1.5)
        a = centro(ImageGrab.grab(), app.rect)
        time.sleep(1)
        b = centro(ImageGrab.grab(), app.rect)
        revisar(ImageChops.difference(a, b).getbbox() is None, "la barra espaciadora pausa")
        tecla(0x20)
        tecla(0x27)  # derecha: +10 s
        tecla(0x46)  # F: pantalla completa
        time.sleep(3)
        app.actualizar()
        ancho, alto = user32.GetSystemMetrics(0), user32.GetSystemMetrics(1)
        revisar(app.rect[2] - app.rect[0] >= ancho and app.rect[3] - app.rect[1] >= alto,
                f"pantalla completa {app.rect} de {ancho}x{alto}")
        se_mueve(app, "8-pelicula-completa")
        tecla(0x1B)  # Esc: sale de pantalla completa
        time.sleep(2)
        app.actualizar()
        se_mueve(app, "9-pelicula-ventana")
        tecla(0x1B)  # Esc: sale del reproductor
        time.sleep(3)
        foto("10-regreso")
        revisar(procesos_mpv() == 0, "salir del reproductor cierra mpv")
    estados = [json.loads(p.read_text(encoding="utf-8")) for p in DATOS.glob("*.json")]
    revisar(any("movie:1" in e.get("progreso", {}) for e in estados), "guarda el progreso")

    print("Canal en vivo (H.264 con MP2) y zapping", flush=True)
    with App("play:live:101", 11) as app:
        se_mueve(app, "11-canal")
        pedidos.clear()
        tecla(0x28)  # abajo: siguiente canal
        time.sleep(4)
        foto("12-zapping")
        revisar(any(p.startswith("/live/") and not p.endswith("/101.ts") for p in pedidos),
                "↓ cambia de canal")
        tecla(0x0D)  # Enter: lista de canales
        time.sleep(1.5)
        foto("13-lista-de-canales")

    revisar(sesion.borrar() and sesion.cargar() is None, "cerrar sesión borra la credencial")
    print(f"\n{len(fallos)} fallas" if fallos else "\nTodo bien")
    return 1 if fallos else 0


if __name__ == "__main__":
    sys.exit(main())
