"""Funciones puras compartidas: texto, tiempos, claves y estado."""
from datetime import datetime
import re
import unicodedata

VERSION_CACHE = 4


def normalizar(texto):
    """Minúsculas y sin acentos, para buscar «peliculas» y «Películas» igual."""
    if texto is None:
        return ""
    base = unicodedata.normalize("NFKD", str(texto))
    base = "".join(c for c in base if not unicodedata.combining(c))
    base = base.casefold()
    return re.sub(r"\s+", " ", base).strip()


def coincide(consulta, nombre):
    """Todas las palabras de la consulta deben aparecer en el nombre."""
    objetivo = normalizar(nombre)
    palabras = [p for p in normalizar(consulta).split(" ") if p]
    return bool(palabras) and all(p in objetivo for p in palabras)


def clave(kind, row):
    if not isinstance(row, dict):
        return f"{kind}:"
    if kind == "series":
        ident = row.get("series_id") or row.get("id")
    elif kind == "episode":
        ident = row.get("id") or row.get("stream_id")
    else:
        ident = row.get("stream_id") or row.get("id")
    return f"{kind}:{ident}"


def orden_value(row):
    for campo in ("added", "last_modified", "lastModified", "releaseDate"):
        try:
            valor = int(row.get(campo) or 0)
        except (TypeError, ValueError):
            valor = 0
        if valor:
            return valor
    try:
        return int(str(row.get("year") or 0)[:4]) * 10000000
    except (TypeError, ValueError):
        return 0


def rating(row):
    for campo in ("rating", "rating_5based"):
        try:
            valor = float(row.get(campo) or 0)
        except (TypeError, ValueError):
            valor = 0
        if valor:
            if campo == "rating_5based" and valor <= 5:
                valor *= 2
            return valor
    return 0.0


def formatear_tiempo(segundos, horas=True):
    try:
        total = max(0, int(float(segundos)))
    except (TypeError, ValueError):
        total = 0
    h, resto = divmod(total, 3600)
    m, s = divmod(resto, 60)
    if horas or h:
        return f"{h}:{m:02d}:{s:02d}"
    return f"{m}:{s:02d}"


def formatear_duracion(minutos):
    try:
        total = int(float(minutos))
    except (TypeError, ValueError):
        return ""
    if total <= 0:
        return ""
    h, m = divmod(total, 60)
    if h and m:
        return f"{h} h {m} min"
    if h:
        return f"{h} h"
    return f"{m} min"


def duracion_desde_texto(texto):
    """Convierte «02:15:30» o «135» (minutos) a segundos."""
    if texto is None:
        return 0
    texto = str(texto).strip()
    if not texto:
        return 0
    if ":" in texto:
        partes = texto.split(":")
        try:
            numeros = [int(p) for p in partes]
        except ValueError:
            return 0
        while len(numeros) < 3:
            numeros.insert(0, 0)
        h, m, s = numeros[-3:]
        return h * 3600 + m * 60 + s
    try:
        return int(float(texto) * 60)
    except ValueError:
        return 0


def porcentaje(posicion, duracion):
    try:
        posicion, duracion = float(posicion), float(duracion)
    except (TypeError, ValueError):
        return 0.0
    if duracion <= 0:
        return 0.0
    return max(0.0, min(100.0, posicion * 100.0 / duracion))


def limpiar_titulo_episodio(titulo, serie=""):
    texto = str(titulo or "").strip()
    if not texto:
        return ""
    if serie:
        prefijo = normalizar(serie)
        for separador in (" - ", " – ", " — "):
            if separador in texto:
                partes = [p.strip() for p in texto.split(separador) if p.strip()]
                if partes and normalizar(partes[0]).startswith(prefijo[: max(4, len(prefijo) // 2)]):
                    return partes[-1]
    return texto


def fila_segura(row):
    """Solo metadatos: nunca URLs de streaming ni credenciales."""
    campos = ("name", "id", "stream_id", "container_extension", "series_name",
              "series_id", "season", "episode_num", "year", "duration",
              "duration_secs", "rating")
    safe = {campo: row.get(campo) for campo in campos if row.get(campo) not in (None, "")}
    cover = str(row.get("cover") or row.get("stream_icon") or "")
    if "image.tmdb.org" in cover:
        safe["cover"] = cover
    return safe


def fecha_corta(marca):
    try:
        return datetime.fromtimestamp(int(marca)).strftime("%d %b %Y").lower()
    except (TypeError, ValueError, OverflowError, OSError):
        return ""


def fecha_hora(marca):
    try:
        return datetime.fromtimestamp(int(marca)).strftime("%d/%m/%Y %H:%M")
    except (TypeError, ValueError, OverflowError, OSError):
        return ""


def recortar(texto, limite=220):
    texto = " ".join(str(texto or "").split())
    if len(texto) <= limite:
        return texto
    return texto[: limite - 1].rstrip() + "…"


# Palabras que se dejan en mayúsculas al limpiar nombres del proveedor.
_SIGLAS = {"USA", "UK", "HBO", "DC", "NFL", "NBA", "NHL", "MLB", "NCAA", "LMP",
           "UFC", "MMA", "WWE", "TV", "VIP", "HD", "UHD", "4K", "FHD", "ESPN",
           "AMC", "TNT", "FOX", "CNN", "BBC", "MTV", "VIX", "MAX", "PPV", "F1", "TV+", "BOX"}
# Nombres propios que conservan mayúscula y acentos que el proveedor omite.
_PROPIOS = {"méxico", "españa", "argentina", "bolivia", "brasil", "colombia", "chile",
            "perú", "ecuador", "venezuela", "uruguay", "paraguay", "guatemala",
            "honduras", "panamá", "cuba", "netflix", "disney+", "hulu", "apple",
            "prime", "paramount", "peacock", "starz", "star+", "telemundo", "claro",
            "atresplayer", "nat", "geo", "marvel", "anime", "latino", "latinos",
            "europa", "italia", "francia", "alemania", "portugal", "canadá"}
_ACENTOS = {"ficcion": "ficción", "animacion": "animación", "accion": "acción",
            "musica": "música", "peliculas": "películas", "pelicula": "película",
            "religion": "religión", "mexico": "méxico", "peru": "perú",
            "panama": "panamá", "canada": "canadá", "telenovelas": "telenovelas",
            "comedia": "comedia", "documentales": "documentales", "clasicos": "clásicos",
            "clasicas": "clásicas", "romanticas": "románticas", "biograficas": "biográficas",
            "mansion": "mansión", "picardia": "picardía"}


def limpiar_categoria(nombre):
    """«VOD - CIENCIA FICCION» → «Ciencia ficcion»; «USA LOCALES» → «USA Locales»."""
    texto = " ".join(str(nombre or "").split())
    texto = re.sub(r"^(VOD|SERIES?|TV|LIVE)\s*[-–|:]\s*", "", texto, flags=re.I)
    texto = texto.replace(" | ", " · ").replace("|", " · ")
    if not texto or texto != texto.upper():
        return texto
    palabras = []
    for indice, palabra in enumerate(texto.split(" ")):
        def tramo(parte, primera):
            limpio = re.sub(r"[^A-Z0-9Ñ+]", "", parte.upper())
            if limpio in _SIGLAS or not any(c.isalpha() for c in parte):
                return parte
            baja = _ACENTOS.get(parte.lower(), parte.lower())
            if baja in _PROPIOS:
                return baja[:1].upper() + baja[1:]
            return baja[:1].upper() + baja[1:] if primera else baja
        partes = palabra.split("-")
        palabras.append("-".join(tramo(p, indice == 0 and n == 0)
                                 for n, p in enumerate(partes)))
    return " ".join(palabras)


def duracion_legible(segundos):
    """Duraciones como «2 h 56 min» o «48 min» (las posiciones siguen en reloj)."""
    try:
        total = int(float(segundos))
    except (TypeError, ValueError):
        return ""
    if total <= 0:
        return ""
    minutos = max(1, round(total / 60))
    return formatear_duracion(minutos)


_ANIO_FINAL = re.compile(r"\s*\((\d{4})\)\s*$")


def anio_de(row):
    """Año del título: el campo year o, si falta, el '(AAAA)' final del nombre."""
    anio = str(row.get("year") or "")[:4]
    if anio.isdigit():
        return anio
    coincidencia = _ANIO_FINAL.search(str(row.get("name") or ""))
    return coincidencia.group(1) if coincidencia else ""


def titulo_visible(row, respaldo=""):
    """Nombre sin el '(AAAA)' final: el año ya va en la línea de datos."""
    nombre = str(row.get("name") or "").strip()
    limpio = _ANIO_FINAL.sub("", nombre).strip()
    return limpio or nombre or respaldo
