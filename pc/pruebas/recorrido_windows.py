"""Recorre la app ya instalada en Windows y guarda capturas de cada paso.

Uso: recorrido_windows.py <kumikiTV.exe> <carpeta de videos> <carpeta de capturas> <parte>
Partes: vistas, pelicula, canal, actualizar. Cada una sirve sola, así que pueden ir a la vez en
equipos distintos. Espera cert.pem y llave.pem en la carpeta actual.
"""
import ctypes
import hashlib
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
sys.stdout.reconfigure(encoding="utf-8")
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


def centro(imagen, rect, margen=3):
    """La ventana sin sus orillas (un tercio por lado): ahí solo hay video."""
    x0, y0, x1, y1 = rect
    ancho, alto = x1 - x0, y1 - y0
    return imagen.convert("RGB").crop((x0 + ancho // margen, y0 + alto // margen,
                                       x1 - ancho // margen, y1 - alto // margen))


class App:
    def __init__(self, vista=None, lista=None, **entorno):
        env = dict(os.environ, REQUESTS_CA_BUNDLE=str(Path("cert.pem").resolve()))
        env.update(entorno)
        if vista:
            env["KUMIKITV_VIEW"] = vista
        self.proc = subprocess.Popen([str(EXE)], env=env)
        esperar(lambda: ventana_de(self.proc.pid)[0], 30)
        if lista:
            esperar(lista, 30)
        time.sleep(3)  # la bienvenida y su cambio a la primera pantalla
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


def guardado(campo):
    """Lo que la app ya escribió en el estado de la cuenta."""
    for archivo in DATOS.glob("*.json"):
        try:
            datos = json.loads(archivo.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            continue
        if isinstance(datos, dict) and campo in datos:
            return datos[campo]
    return None


def vistas(pedidos):
    with App():
        foto("1-acceso")
    abrir_sesion()
    with App(lista=lambda: "/cartel.jpg" in pedidos):
        foto("2-inicio")
        revisar("/cartel.jpg" in pedidos, "entra sola con la sesión guardada y pide carátulas")
    for numero, vista in enumerate(("live", "movie", "series", "detail:movie:1", "detail:series:1",
                                    "account"), 3):
        pedidos.clear()
        with App(vista, lambda: "/player_api.php" in pedidos):
            time.sleep(1)
            foto(f"{numero}-{vista.replace(':', '-')}")
    medidas = Path("fluidez.txt").resolve()
    with App("fluidez", KUMIKITV_FLUIDEZ=str(medidas)):
        revisar(esperar(medidas.exists, 20), "recorre las secciones midiendo la fluidez")
    if medidas.exists():
        print(medidas.read_text(encoding="utf-8"))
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
        limpio = centro(ImageGrab.grab(), app.rect, 12)
        tecla(0x41)  # A: menú de audio, encima del video
        time.sleep(0.8)
        menu = centro(foto("2b-menu-de-audio"), app.rect, 12)
        cambio = ImageChops.difference(menu, limpio).convert("L").point(lambda v: 255 * (v > 60))
        revisar(cambio.getbbox() is not None, f"se abre el menú de audio {cambio.getbbox()}")
        for codigo in (0x28, 0x28, 0x0D):  # abajo, abajo, Enter: el segundo audio
            tecla(codigo)
            time.sleep(0.2)
        revisar(esperar(lambda: guardado("idioma_audio") == "spa", 5),
                f"cambia el audio y lo recuerda ({guardado('idioma_audio')})")
        tecla(0x53)  # S: subtítulos
        time.sleep(0.8)
        foto("2c-menu-de-subtitulos")
        for codigo in (0x26, 0x0D):  # arriba: el último, en inglés
            tecla(codigo)
            time.sleep(0.2)
        revisar(esperar(lambda: guardado("idioma_sub") == "eng", 5),
                f"cambia los subtítulos y los recuerda ({guardado('idioma_sub')})")
        time.sleep(1)
        foto("2d-con-subtitulos")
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
    revisar("movie:1" in (guardado("progreso") or {}), "guarda el progreso")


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
        placa = foto("2-zapping")
        time.sleep(5)  # la placa se quita sola; el canal 2 es una imagen fija
        for paso in (0, 40):  # con los controles a la vista el video mide lo mismo
            user32.SetCursorPos(600 + paso, 300 + paso)
            time.sleep(0.5)
        limpio = foto("3-sin-placa")
        tecla(0x0D)  # Enter: lista de canales
        time.sleep(1.2)
        lista = foto("4-lista-de-canales")
        for nombre, imagen in (("la placa del canal", placa), ("la lista de canales", lista)):
            recorte = centro(limpio, app.rect, 8)
            # Con umbral: la compresión del video varía un poco de un cuadro a otro.
            cambio = ImageChops.difference(centro(imagen, app.rect, 8), recorte).convert("L")
            zona = cambio.point(lambda v: 255 if v > 40 else 0).getbbox()
            revisar(zona is not None and 200 < zona[2] - zona[0] < recorte.width * 0.8,
                    f"se ve {nombre} sobre el video {zona}")


def boton_claro(app):
    """Centro del botón principal: la franja más larga de su color, arriba a la derecha."""
    x0, y0, x1, _ = app.rect
    imagen = ImageGrab.grab().convert("RGB").crop((x0, y0, x1, y0 + 220))
    mejor = (0, 0, 0)
    for y in range(0, imagen.height, 3):
        racha = 0
        for x in range(imagen.width):
            if all(abs(a - b) < 6 for a, b in zip(imagen.getpixel((x, y)), (0xC0, 0xAD, 0xFF))):
                racha += 1
                if racha > mejor[0]:
                    mejor = (racha, x0 + x - racha // 2, y0 + y)
            else:
                racha = 0
    return mejor[1:] if mejor[0] >= 40 else None


def actualizar(pedidos):
    """Aviso de versión nueva: GitHub de verdad y luego una actualización completa."""
    carpeta = DATOS / "actualizacion"
    # El aviso del celular sirve para comprobar certificados, descarga y SHA-256
    # reales de GitHub: su archivo se baja, pero nunca se abre.
    real = ("https://raw.githubusercontent.com/jefth1/Kumiki_TV_APPS/main/movil/version.json")
    env = {"KUMIKITV_VERSIONES": real, "REQUESTS_CA_BUNDLE": ""}
    with App(lista=lambda: list(carpeta.glob("*.exe")), **env):
        foto("1-aviso-github")
        revisar(bool(list(carpeta.glob("*.exe"))), "consulta GitHub, descarga y comprueba el archivo")

    # Se «actualiza» con este mismo instalador, anunciado como versión 999.
    instalador = next(MEDIOS.parent.glob("kumikiTV-Windows/*.exe"))
    datos = instalador.read_bytes()
    aviso = {"codigo": 999, "nombre": "9.9.9", "novedades": ["Versión de prueba."],
             "archivo": servidor_falso.BASE + "/instalador.exe", "tamano": len(datos),
             "sha256": "0" * 64}
    servidor_falso.archivos["/version.json"] = lambda: json.dumps(aviso).encode()
    servidor_falso.archivos["/instalador.exe"] = lambda: datos
    env = {"KUMIKITV_VERSIONES": servidor_falso.BASE + "/version.json"}
    with App(lista=lambda: "/instalador.exe" in pedidos, **env):
        time.sleep(2)
        foto("2-descarga-alterada")
        revisar("/instalador.exe" in pedidos and not list(carpeta.glob("*")),
                "rechaza una descarga que no coincide con lo publicado")

    aviso["sha256"] = hashlib.sha256(datos).hexdigest()
    marca = EXE.parent / "_internal" / "marca-version-vieja.txt"
    marca.write_text("la actualización debe quitar este archivo")
    app = App(lista=lambda: list(carpeta.glob("*.exe")), **env)
    foto("3-aviso")
    punto = boton_claro(app)
    revisar(punto is not None, "se ve el botón «Actualizar»")
    if punto:
        user32.SetCursorPos(*punto)
        user32.mouse_event(2, 0, 0, 0, 0)
        user32.mouse_event(4, 0, 0, 0, 0)
    revisar(esperar(lambda: app.proc.poll() is not None, 10), "la app se cierra para actualizarse")

    def abiertas():
        lista = subprocess.run(["tasklist", "/fi", "imagename eq kumikiTV.exe", "/fo", "csv", "/nh"],
                               capture_output=True, text=True).stdout
        return [int(f.split('","')[1]) for f in lista.splitlines() if f.startswith('"kumikiTV.exe"')]

    revisar(esperar(lambda: abiertas() and ventana_de(abiertas()[0])[0], 60),
            "se vuelve a abrir sola")
    revisar(not marca.exists(), "los archivos de la versión anterior se reemplazaron")
    time.sleep(2)
    foto("4-actualizada")
    for pid in abiertas():
        subprocess.run(["taskkill", "/f", "/pid", str(pid)], capture_output=True)


def main():
    parte = {"vistas": vistas, "pelicula": pelicula, "canal": canal,
             "actualizar": actualizar}[sys.argv[4]]
    print(f"Pantalla de {user32.GetSystemMetrics(0)}x{user32.GetSystemMetrics(1)}", flush=True)
    parte(servidor_falso.iniciar(MEDIOS, "cert.pem", "llave.pem"))
    print(f"\n{len(fallos)} fallas" if fallos else "\nTodo bien")
    return 1 if fallos else 0


if __name__ == "__main__":
    sys.exit(main())
