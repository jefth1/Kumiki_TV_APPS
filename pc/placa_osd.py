"""Placas sobre el vídeo, dibujadas con eventos ASS para el osd-overlay de mpv.

GTK no puede dibujar encima del vídeo incrustado: todo lo que se ve sobre la
imagen (placa de canal, lista de canales, número tecleado) lo pinta mpv. Las
medidas se piensan a 1080 px de alto y se escalan al tamaño real del OSD.
"""
from datetime import datetime
import time

TINTA = "141517"
PAPEL = "EFEEEA"
TENUE = "B8B6B1"
APAGADO = "8E8C88"
FILETE = "3A3C3F"
LILA = "DCDDF3"
GRIS_BARRA = "34363A"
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


def _rect(x, y, w, h, color, alfa="00", borde=0, color_borde=FILETE):
    return (f"{{\\an7\\pos(0,0)\\bord{borde:.1f}\\shad0\\1c{_c(color)}\\1a&H{alfa}&"
            f"\\3c{_c(color_borde)}\\p1}}m {x:.0f} {y:.0f} l {x + w:.0f} {y:.0f} "
            f"{x + w:.0f} {y + h:.0f} {x:.0f} {y + h:.0f}{{\\p0}}")


def _cruces(x, y, w, h, s):
    """Cuatro cruces de registro en lila, por fuera de las esquinas."""
    salida, brazo, grueso = 12 * s, 14 * s, max(2.0, 2 * s)
    partes = []
    for cx, cy in ((x - salida, y - salida), (x + w + salida, y - salida),
                   (x - salida, y + h + salida), (x + w + salida, y + h + salida)):
        partes.append(f"m {cx - brazo:.0f} {cy - grueso / 2:.0f} l {cx + brazo:.0f} "
                      f"{cy - grueso / 2:.0f} {cx + brazo:.0f} {cy + grueso / 2:.0f} "
                      f"{cx - brazo:.0f} {cy + grueso / 2:.0f}")
        partes.append(f"m {cx - grueso / 2:.0f} {cy - brazo:.0f} l {cx + grueso / 2:.0f} "
                      f"{cy - brazo:.0f} {cx + grueso / 2:.0f} {cy + brazo:.0f} "
                      f"{cx - grueso / 2:.0f} {cy + brazo:.0f}")
    return (f"{{\\an7\\pos(0,0)\\bord0\\shad0\\1c{_c(LILA)}\\p1}}" + " ".join(partes)
            + "{\\p0}")


def _texto(x, y, texto, tam, color=PAPEL, fuente=LETRA, negrita=False, ancla=7, borde=0):
    return (f"{{\\an{ancla}\\pos({x:.0f},{y:.0f})\\bord{borde:.1f}\\3c{_c(TINTA)}\\shad0\\fn{fuente}\\fs{tam:.0f}"
            f"\\b{1 if negrita else 0}\\1c{_c(color)}}}{texto}")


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
    ev = [_rect(x, y, w, h, TINTA, "0C", max(1.0, s), FILETE), _cruces(x, y, w, h, s)]

    numero = str(row.get("num") or "")
    tam = 58 * s
    ev.append(_texto(x + pad, y + 30 * s, numero, tam, TENUE, MONO))
    x_nombre = x + pad + (len(numero) * 0.56 * tam + 24 * s if numero else 0)
    derecha = f"EN VIVO  ·  {time.strftime('%H:%M')}"
    ev.append(_texto(x + w - pad, y + 44 * s, derecha, 28 * s, LILA, MONO, ancla=9))
    ancho_nombre = (x + w - pad - 300 * s) - x_nombre
    ev.append(_texto(x_nombre, y + 30 * s,
                     _cortar(row.get("name") or "Canal", ancho_nombre, tam), tam, PAPEL,
                     negrita=True))

    if con_guia:
        tam2 = 36 * s
        titulo = _cortar(actual.get("title") or "Programa sin título", w - 2 * pad - 130 * s,
                         tam2)
        ev.append(_texto(x + pad, y + 116 * s,
                         f"{{\\1c{_c(TENUE)}}}Ahora   {{\\1c{_c(PAPEL)}}}{titulo}", tam2))
        barra_w = w - 2 * pad - 130 * s
        avance = max(0.0, min(1.0, (time.time() - actual["start"])
                              / max(1, actual["end"] - actual["start"])))
        by = y + 176 * s
        ev.append(_rect(x + pad, by, barra_w, 4 * s, GRIS_BARRA))
        ev.append(_rect(x + pad, by, max(1, barra_w * avance), 4 * s, LILA))
        ev.append(_texto(x + w - pad, by + 2 * s, _hora(actual["end"]), 30 * s, TENUE, MONO,
                         ancla=6))
        if siguiente:
            tam3 = 30 * s
            despues = _cortar(f"Después  {_hora(siguiente['start'])}  "
                              f"{siguiente.get('title') or ''}", w - 2 * pad, tam3)
            ev.append(_texto(x + pad, y + 204 * s, despues, tam3, APAGADO))
    else:
        texto = "Sin guía de programación"
        if categoria:
            texto = f"{categoria}  ·  {texto}"
        ev.append(_texto(x + pad, y + 112 * s, _cortar(texto, w - 2 * pad, 32 * s),
                         32 * s, APAGADO))
    ayuda = "↑ ↓ cambiar canal   ·   Enter lista de canales   ·   Esc guía"
    ev.append(_texto(x, y - 34 * s, ayuda, 26 * s, PAPEL, ancla=1, borde=3 * s))
    return "\n".join(ev)


def panel_canales(ancho, alto, canales, indice, epg, titulo="Canales"):
    """Lista de 7 canales alrededor del elegido; la fila con foco va en papel."""
    s = alto / 1080
    filas = 7
    fila_h = 96 * s
    w = min(ancho - 160 * s, 980 * s)
    cabecera = 78 * s
    pie = 64 * s
    h = cabecera + filas * fila_h + pie
    x = 80 * s
    y = max(40 * s, (alto - h) / 2)
    pad = 36 * s
    ev = [_rect(x, y, w, h, TINTA, "0C", max(1.0, s), FILETE)]
    ev.append(_texto(x + pad, y + 24 * s, _cortar(titulo, w - 2 * pad, 32 * s), 32 * s,
                     TENUE))
    total = len(canales)
    inicio = max(0, min(indice - filas // 2, total - filas))
    for n, i in enumerate(range(inicio, min(total, inicio + filas))):
        row = canales[i]
        fy = y + cabecera + n * fila_h
        foco = i == indice
        tinta_txt = TINTA if foco else PAPEL
        tinta_sub = "55575B" if foco else APAGADO
        if foco:
            ev.append(_rect(x, fy, w, fila_h, PAPEL))
            ev.append(_cruces(x, fy, w, fila_h, s))
        else:
            ev.append(_rect(x + pad, fy + fila_h - max(1, s), w - 2 * pad, max(1, s), "27282B"))
        numero = str(row.get("num") or "")
        ev.append(_texto(x + pad + 96 * s, fy + 18 * s, numero, 38 * s,
                         TINTA if foco else TENUE, MONO, ancla=9))
        ev.append(_texto(x + pad + 124 * s, fy + 14 * s,
                         _cortar(row.get("name") or "Canal", w - 2 * pad - 140 * s, 38 * s),
                         38 * s, tinta_txt, negrita=True))
        actual = epg.get(row.get("stream_id"))
        sub = (actual.get("title") if actual else "") or ""
        if sub:
            ev.append(_texto(x + pad + 124 * s, fy + 58 * s,
                             _cortar(sub, w - 2 * pad - 140 * s, 26 * s), 26 * s, tinta_sub))
    ev.append(_texto(x + pad, y + h - 22 * s,
                     "↑ ↓ elegir   ·   Enter ver   ·   Esc cerrar", 26 * s, TENUE, ancla=1))
    ev.append(_texto(x + w - pad, y + h - 22 * s, f"{indice + 1} de {total}", 26 * s,
                     TENUE, MONO, ancla=3))
    return "\n".join(ev)


def marcador_numero(ancho, alto, numero, nombre=None):
    """Número tecleado, arriba a la derecha, en el lila del sello."""
    s = alto / 1080
    tam = 72 * s
    texto = f"{numero}_" if len(numero) < 4 else numero
    w = max(220 * s, len(texto) * 0.6 * tam + 80 * s)
    h = 120 * s
    x = ancho - 80 * s - w
    y = 80 * s
    ev = [_rect(x, y, w, h, LILA), _texto(x + w / 2, y + h / 2, texto, tam, TINTA, MONO,
                                           negrita=True, ancla=5)]
    if nombre:
        ev.append(_texto(x + w, y + h + 18 * s, _cortar(nombre, 600 * s, 30 * s), 30 * s,
                         PAPEL, ancla=9))
    return "\n".join(ev)
