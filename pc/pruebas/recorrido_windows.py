"""Recorre la app ya instalada en Windows y guarda capturas de cada paso.

Uso: recorrido_windows.py <kumikiTV.exe> <carpeta de videos> <carpeta de capturas> <parte>
Partes: vistas, pelicula, canal. Cada una sirve sola, así que pueden ir a la vez en
equipos distintos. Espera cert.pem y llave.pem en la carpeta actual.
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


def esperar(condicion, segundos=15):
    """Espera a que algo ocurra, sin gastar el tiempo completo si ya pasó."""
    limite = time.monotonic() + segundos
    while time.monotonic() < limite:
        if condicion():
            return True
        time.sleep(0.15)
    return bool(condicion())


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
    def __init__(self, vista=None, lista=None):
        env = dict(os.environ, REQUESTS_CA_BUNDLE=str(Path("cert.pem").resolve()))
        if vista:
            env["KUMIKITV_VIEW"] = vista
        self.proc = subprocess.Popen([str(EXE)], env=env)
        esperar(lambda: ventana_de(self.proc.pid)[0], 30)
        if lista:
            esperar(lista, 30)
        time.sleep(2)  # lo que tarda en pintarse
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
        revisar(esperar(lambda: procesos_mpv() == 0, 4), "no queda mpv abierto")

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


def abrir_sesion():
    cuenta = (servidor_falso.BASE, servidor_falso.USUARIO, servidor_falso.CLAVE)
    revisar(sesion.guardar(*cuenta), "guarda la sesión en el Administrador de credenciales")
    revisar(sesion.cargar() == dict(zip(("servidor", "usuario", "clave"), cuenta)),
            "recupera la misma sesión")


def vistas(pedidos):
    with App():
        foto("1-acceso")
    abrir_sesion()
    with App(lista=lambda: "/cartel.jpg" in pedidos):
        foto("2-inicio")
        revisar("/cartel.jpg" in pedidos, "entra sola con la sesión guardada y pide carátulas")
    for numero, vista in enumerate(("live", "movie", "detail:movie:1"), 3):
        with App(vista):
            foto(f"{numero}-{vista.replace(':', '-')}")
    revisar(sesion.borrar() and sesion.cargar() is None, "cerrar sesión borra la credencial")


def pelicula(pedidos):
    """HEVC de 10 bits con E-AC-3, en MKV."""
    abrir_sesion()
    with App("play:movie:1", lambda: any(p.startswith("/movie/") for p in pedidos)) as app:
        se_mueve(app, "1-pelicula")
        revisar(procesos_mpv() == 1, "un solo mpv")
        x0, y0, x1, y1 = app.rect
        time.sleep(3)  # los controles se ocultan a los 3 s
        for paso in (0, 40):
            user32.SetCursorPos((x0 + x1) // 2 + paso, (y0 + y1) // 2 + paso)
            time.sleep(0.4)
        foto("2-controles")
        tecla(0x20)  # espacio: pausa
        time.sleep(1.2)
        a = centro(ImageGrab.grab(), app.rect)
        time.sleep(0.8)
        b = centro(ImageGrab.grab(), app.rect)
        revisar(ImageChops.difference(a, b).getbbox() is None, "la barra espaciadora pausa")
        tecla(0x20)
        tecla(0x27)  # derecha: +10 s
        ancho, alto = user32.GetSystemMetrics(0), user32.GetSystemMetrics(1)

        def completa():
            app.actualizar()
            r = app.rect
            return r and r[2] - r[0] >= ancho and r[3] - r[1] >= alto

        tecla(0x46)  # F: pantalla completa
        revisar(esperar(completa, 6), f"pantalla completa {app.rect} de {ancho}x{alto}")
        time.sleep(1)
        se_mueve(app, "3-completa")
        tecla(0x1B)  # Esc: sale de pantalla completa
        revisar(esperar(lambda: not completa(), 6), "Esc sale de pantalla completa")
        time.sleep(1)
        se_mueve(app, "4-ventana")
        tecla(0x1B)  # Esc: sale del reproductor
        revisar(esperar(lambda: procesos_mpv() == 0, 6), "salir del reproductor cierra mpv")
        time.sleep(1)
        foto("5-regreso")
    estados = [json.loads(p.read_text(encoding="utf-8")) for p in DATOS.glob("*.json")]
    revisar(any("movie:1" in e.get("progreso", {}) for e in estados), "guarda el progreso")


def canal(pedidos):
    """Canal en vivo (H.264 con MP2) y zapping."""
    abrir_sesion()
    with App("play:live:101", lambda: any(p.startswith("/live/") for p in pedidos)) as app:
        se_mueve(app, "1-canal")
        pedidos.clear()
        tecla(0x28)  # abajo: siguiente canal
        revisar(esperar(lambda: any(p.startswith("/live/") and not p.endswith("/101.ts")
                                    for p in pedidos), 8), "la flecha abajo cambia de canal")
        time.sleep(1.5)
        foto("2-zapping")
        tecla(0x0D)  # Enter: lista de canales
        time.sleep(1.2)
        foto("3-lista-de-canales")


def main():
    parte = {"vistas": vistas, "pelicula": pelicula, "canal": canal}[sys.argv[4]]
    parte(servidor_falso.iniciar(MEDIOS, "cert.pem", "llave.pem"))
    print(f"\n{len(fallos)} fallas" if fallos else "\nTodo bien")
    return 1 if fallos else 0


if __name__ == "__main__":
    sys.exit(main())
