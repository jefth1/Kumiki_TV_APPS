"""Placas sobre el video, dibujadas con eventos ASS para el osd-overlay de mpv.

GTK no puede dibujar encima del video incrustado: todo lo que se ve sobre la
imagen (placa de canal, lista de canales, número tecleado) lo pinta mpv. Las
medidas se piensan a 1080 px de alto y se escalan al tamaño real del OSD.
"""
from datetime import datetime
import time

FONDO = "0A0C20"
SUPERFICIE = "14172F"
FILETE = "343960"
PAPEL = "F6F3EF"
SUAVE = "B9BAD0"
APAGADO = "9A9CBD"
LILA = "C0ADFF"
AVISO = "FFB469"
SOBRE_PAPEL = "4C4F6E"
LETRA = "Geist"
MONO = "Geist Mono"


def _c(hex6):
    """#RRGGBB → &HBBGGRR& (orden de ASS)."""
    return f"&H{hex6[4:6]}{hex6[2:4]}{hex6[0:2]}&"


def _txt(texto):
    texto = str(texto or "").replace("\\", "/").replace("{", "(").replace("}", ")")
    return " ".join(texto.split())


def _cortar(texto, ancho_px, tam, mono=False):
    texto = _txt(texto)
    caben = max(4, int(ancho_px / (tam * (0.6 if mono else 0.53))))
    return texto if len(texto) <= caben else texto[:caben - 1].rstrip() + "…"


def _rect(x, y, w, h, color, alfa="00", borde=0, color_borde=FILETE, radio=0):
    r = min(radio, w / 2, h / 2)
    x1, y1, k = x + w, y + h, r * 0.4477       # lo que falta para que la curva sea un círculo
    n = lambda *puntos: " ".join(f"{p:.1f}" for p in puntos)  # noqa: E731
    if r <= 0:
        figura = f"m {n(x, y)} l {n(x1, y, x1, y1, x, y1)}"
    else:
        figura = (f"m {n(x + r, y)} l {n(x1 - r, y)} b {n(x1 - k, y, x1, y + k, x1, y + r)} "
                  f"l {n(x1, y1 - r)} b {n(x1, y1 - k, x1 - k, y1, x1 - r, y1)} "
                  f"l {n(x + r, y1)} b {n(x + k, y1, x, y1 - k, x, y1 - r)} "
                  f"l {n(x, y + r)} b {n(x, y + k, x + k, y, x + r, y)}")
    return (f"{{\\an7\\pos(0,0)\\bord{borde:.1f}\\shad0\\1c{_c(color)}\\1a&H{alfa}&"
            f"\\3c{_c(color_borde)}\\p1}}{figura}{{\\p0}}")


def _texto(x, y, texto, tam, color=PAPEL, fuente=LETRA, negrita=False, ancla=7, borde=0):
    # La letra que trae la app es variable y mpv no le saca la negrita: se engruesa con su orilla.
    orilla = FONDO
    if negrita and not borde:
        borde, orilla = tam * 0.017, color
    return (f"{{\\an{ancla}\\pos({x:.0f},{y:.0f})\\bord{borde:.2f}\\3c{_c(orilla)}\\shad0"
            f"\\fn{fuente}\\fs{tam:.0f}\\b0\\1c{_c(color)}}}{texto}")


def _hora(ts):
    return datetime.fromtimestamp(ts).strftime("%H:%M")


def placa_canal(ancho, alto, row, actual, siguiente, categoria=""):
    """Placa abajo a la izquierda: número, nombre, ahora con barra, después."""
    s = alto / 1080
    w = min(ancho - 160 * s, 1120 * s)
    con_guia = actual is not None
    h = (262 if con_guia else 178) * s
    x = 80 * s
    y = alto - 80 * s - h
    pad = 40 * s
    ev = [_rect(x, y, w, h, FONDO, "14", max(1.0, s), FILETE, 26 * s)]

    numero = str(row.get("num") or "")
    tam = 58 * s
    ev.append(_texto(x + pad, y + 30 * s, numero, tam, LILA, MONO))
    x_nombre = x + pad + (len(numero) * 0.56 * tam + 24 * s if numero else 0)
    ev.append(_texto(x + w - pad, y + 44 * s,
                     f"{{\\1c{_c(AVISO)}}}En vivo{{\\1c{_c(SUAVE)}}}   {time.strftime('%H:%M')}",
                     28 * s, SUAVE, ancla=9))
    ancho_nombre = (x + w - pad - 280 * s) - x_nombre
    ev.append(_texto(x_nombre, y + 30 * s,
                     _cortar(row.get("name") or "Canal", ancho_nombre, tam), tam, PAPEL,
                     negrita=True))

    if con_guia:
        tam2 = 36 * s
        titulo = _cortar(actual.get("title") or "Programa sin título", w - 2 * pad, tam2)
        ev.append(_texto(x + pad, y + 112 * s, titulo, tam2))
        barra_w = w - 2 * pad - 130 * s
        avance = max(0.0, min(1.0, (time.time() - actual["start"])
                              / max(1, actual["end"] - actual["start"])))
        by = y + 174 * s
        ev.append(_rect(x + pad, by, barra_w, 6 * s, FILETE, radio=3 * s))
        ev.append(_rect(x + pad, by, max(6 * s, barra_w * avance), 6 * s, LILA, radio=3 * s))
        ev.append(_texto(x + w - pad, by + 3 * s, _hora(actual["end"]), 30 * s, SUAVE, MONO,
                         ancla=6))
        if siguiente:
            tam3 = 30 * s
            despues = _cortar(f"Después, {_hora(siguiente['start'])}  ·  "
                              f"{siguiente.get('title') or ''}", w - 2 * pad, tam3)
            ev.append(_texto(x + pad, y + 202 * s, despues, tam3, APAGADO))
    else:
        texto = "Sin guía de programación"
        if categoria:
            texto = f"{categoria}  ·  {texto}"
        ev.append(_texto(x + pad, y + 112 * s, _cortar(texto, w - 2 * pad, 32 * s),
                         32 * s, APAGADO))
    ayuda = "↑ ↓ cambiar canal   ·   Enter lista de canales   ·   Esc guía"
    ev.append(_texto(x + 4 * s, y - 18 * s, ayuda, 26 * s, PAPEL, ancla=1, borde=3 * s))
    return "\n".join(ev)


def panel_canales(ancho, alto, canales, indice, epg, titulo="Canales"):
    """Lista de 7 canales alrededor del elegido; la fila elegida va en papel."""
    s = alto / 1080
    filas = 7
    fila_h = 96 * s
    w = min(ancho - 160 * s, 980 * s)
    cabecera = 84 * s
    pie = 68 * s
    h = cabecera + filas * fila_h + pie
    x = 80 * s
    y = max(40 * s, (alto - h) / 2)
    pad = 36 * s
    ev = [_rect(x, y, w, h, FONDO, "14", max(1.0, s), FILETE, 26 * s)]
    ev.append(_texto(x + pad, y + 26 * s, _cortar(titulo, w - 2 * pad, 34 * s), 34 * s, PAPEL,
                     negrita=True))
    total = len(canales)
    inicio = max(0, min(indice - filas // 2, total - filas))
    for n, i in enumerate(range(inicio, min(total, inicio + filas))):
        row = canales[i]
        fy = y + cabecera + n * fila_h
        foco = i == indice
        if foco:
            ev.append(_rect(x + 14 * s, fy + 2 * s, w - 28 * s, fila_h - 4 * s, PAPEL,
                            radio=16 * s))
        numero = str(row.get("num") or "")
        medio = fy + fila_h / 2
        ev.append(_texto(x + pad + 96 * s, medio, numero, 34 * s,
                         SOBRE_PAPEL if foco else SUAVE, MONO, ancla=6))
        actual = epg.get(row.get("stream_id"))
        sub = (actual.get("title") if actual else "") or ""
        ev.append(_texto(x + pad + 124 * s, medio - (15 * s if sub else 0),
                         _cortar(row.get("name") or "Canal", w - 2 * pad - 140 * s, 38 * s),
                         38 * s, FONDO if foco else PAPEL, negrita=True, ancla=4))
        if sub:
            ev.append(_texto(x + pad + 124 * s, medio + 22 * s,
                             _cortar(sub, w - 2 * pad - 140 * s, 26 * s), 26 * s,
                             SOBRE_PAPEL if foco else APAGADO, ancla=4))
    ev.append(_texto(x + pad, y + h - 22 * s,
                     "↑ ↓ elegir   ·   Enter ver   ·   Esc cerrar", 26 * s, SUAVE, ancla=1))
    ev.append(_texto(x + w - pad, y + h - 22 * s, f"{indice + 1} de {total}", 26 * s,
                     SUAVE, MONO, ancla=3))
    return "\n".join(ev)


def marcador_numero(ancho, alto, numero, nombre=None):
    """Número tecleado, arriba a la derecha, en una pastilla lila."""
    s = alto / 1080
    tam = 72 * s
    texto = f"{numero}_" if len(numero) < 4 else numero
    w = max(220 * s, len(texto) * 0.6 * tam + 90 * s)
    h = 120 * s
    x = ancho - 80 * s - w
    y = 80 * s
    ev = [_rect(x, y, w, h, LILA, radio=h / 2),
          _texto(x + w / 2, y + h / 2, texto, tam, FONDO, MONO, negrita=True, ancla=5)]
    if nombre:
        ev.append(_texto(x + w - 10 * s, y + h + 18 * s, _cortar(nombre, 600 * s, 32 * s), 32 * s,
                         PAPEL, negrita=True, ancla=9, borde=3 * s))
    return "\n".join(ev)
