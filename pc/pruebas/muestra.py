"""Catálogo inventado con carátulas dibujadas aquí mismo: para capturas y pruebas sin internet.

`instalar()` sustituye al proveedor y a las descargas de imágenes; no usa red ni marcas ajenas.
"""
import io
import math
import random
import time
from datetime import datetime

import cairo

COSAS = ("Faro", "Puerto", "Tren", "Bosque", "Verano", "Río", "Eclipse", "Jardín", "Desierto",
         "Invierno", "Mapa", "Espejo", "Reloj", "Volcán", "Laberinto", "Huracán", "Archipiélago",
         "Lobo", "Teatro", "Observatorio", "Molino", "Carnaval", "Glaciar", "Puente")
DE = ("de noviembre", "sin ti", "de los gatos", "nocturno", "de cristal", "al norte", "perdido",
      "de la costa", "en llamas", "de papel", "del este", "a medianoche", "de invierno", "secreto",
      "bajo el agua", "de Clara", "sin fin", "de los Reyes", "del fin del mundo", "azul")
GENEROS = ("VOD - ACCION", "VOD - DRAMA", "VOD - COMEDIA", "VOD - TERROR", "VOD - CIENCIA FICCION",
           "VOD - ANIMACION", "VOD - DOCUMENTALES", "VOD - ROMANTICAS", "VOD - SUSPENSO",
           "VOD - FAMILIAR", "VOD - CLASICAS", "VOD - AVENTURA")
CANALES = (("MEXICO", ("Canal Puerto", "Señal 11", "Barrio Norte", "Canal Uno", "Retro TV",
                       "Horizonte", "Canal 7", "La Plaza")),
           ("DEPORTES", ("Fútbol Max", "Deportes Uno", "Señal Deportiva", "Ring TV", "Pista 1")),
           ("NOTICIAS", ("Noticias 24", "El Reporte", "Primera Hora", "Mundo Ya")),
           ("INFANTILES", ("Canal Peque", "Dibujos TV", "Mini Club")),
           ("PELICULAS", ("Cine Noche", "Estreno TV", "Función Doble")),
           ("MUSICA", ("Ritmo TV", "Bolero", "Alta Voz")),
           ("DOCUMENTALES", ("Planeta", "Historia Viva", "Taller")))
PROGRAMAS = ("Noticias de la mañana", "Cocina de temporada", "El partido de la jornada",
             "Tarde de concursos", "Documental: la ballena gris", "Los gatos del puerto",
             "Película: El tren nocturno", "Charlas con café", "Resumen deportivo", "Vecinos")
SINOPSIS = ("Clara regresa al pueblo donde creció para vender la casa de su abuela, pero el faro "
            "que llevaba veinte años apagado vuelve a encenderse esa misma noche. Entre cartas sin "
            "remitente y un vecino que asegura haberla visto partir, tendrá que decidir si quiere "
            "saber qué pasó en realidad. Mientras tanto, la tormenta más grande de la década se "
            "acerca a la costa y nadie en el puerto parece dispuesto a hablar de aquel invierno.")


def catalogo(peliculas=12000, series=4000, canales=600):
    azar = random.Random(7)
    ahora = int(time.time())
    fotos = "https://imagenes.test"

    def titulos(cuantos, tipo, grupos):
        filas = []
        for n in range(1, cuantos + 1):
            nombre = f"{COSAS[(n * 7) % len(COSAS)]} {DE[(n * 3 + n // 24) % len(DE)]}"
            nombre = nombre if n < 200 else f"{nombre} {n}"
            fila = {"num": n, "name": f"{nombre} ({2026 - n % 14})",
                    "category_id": str(azar.randint(1, len(grupos))),
                    "rating": f"{azar.uniform(4.8, 9.1):.1f}", "added": str(ahora - n * 5400)}
            fila.update({"stream_id": n, "stream_icon": f"{fotos}/p{n}.jpg",
                         "container_extension": "mkv"} if tipo == "movie" else
                        {"series_id": n, "cover": f"{fotos}/s{n}.jpg", "plot": SINOPSIS,
                         "last_modified": fila["added"], "genre": "Drama, Misterio"})
            filas.append(fila)
        return filas

    vivos = []
    for n in range(1, canales + 1):
        cat = (n * 5) % len(CANALES)
        nombres = CANALES[cat][1]
        nombre = nombres[(n // len(CANALES)) % len(nombres)]
        fila = {"num": n, "name": nombre if n < 60 else f"{nombre} {n}", "stream_id": 5000 + n,
                "category_id": str(cat + 1)}
        if n % 5:
            fila["epg_channel_id"] = f"c{n}"
        if n % 3:
            fila["stream_icon"] = f"{fotos}/c{n}.png"
        vivos.append(fila)
    return {
        "get_live_streams": vivos,
        "get_live_categories": [{"category_id": str(i + 1), "category_name": c}
                                for i, (c, _) in enumerate(CANALES)],
        "get_vod_streams": titulos(peliculas, "movie", GENEROS),
        "get_vod_categories": [{"category_id": str(i + 1), "category_name": c}
                               for i, c in enumerate(GENEROS)],
        "get_series": titulos(series, "series", GENEROS),
        "get_series_categories": [{"category_id": str(i + 1),
                                   "category_name": c.replace("VOD", "SERIES")}
                                  for i, c in enumerate(GENEROS)],
    }


def respuesta(accion, opciones, datos):
    ahora = int(time.time())
    if accion in datos:
        return datos[accion]
    if accion == "get_short_epg":
        n = int(opciones["stream_id"])
        inicio = ahora - (n * 311) % 3000 - 200
        return {"epg_listings": [
            {"title": PROGRAMAS[(n + i) % len(PROGRAMAS)], "start_timestamp": inicio + i * 3600,
             "stop_timestamp": inicio + (i + 1) * 3600} for i in range(3)]}
    detalle = {"plot": SINOPSIS, "genre": "Drama, Misterio", "director": "Ana Ruiz",
               "cast": "Sofía Galván, Iván Herrera, Paula Ibarra, Leo Paz, Marta Quintero",
               "country": "México", "duration_secs": 6720, "mpaa_rating": "PG-13",
               "youtube_trailer": "abc", "backdrop_path": ["https://imagenes.test/fondo.jpg"]}
    if accion == "get_vod_info":
        return {"info": detalle}
    if accion == "get_series_info":
        nombres = ("La llegada", "Marea baja", "Cartas sin remitente", "El vecino", "Tormenta",
                   "La casa vacía", "Los que se fueron", "Luz de bengala", "Regreso", "El faro")
        return {"info": detalle, "episodes": {str(t): [
            {"id": str(t * 1000 + n), "episode_num": n, "title": nombres[(n + t) % 10],
             "container_extension": "mkv",
             "info": {"duration_secs": 2700 + n * 40, "plot": SINOPSIS[n * 9:],
                      "movie_image": f"https://imagenes.test/e{t}{n}.jpg"}}
            for n in range(1, 11)] for t in range(1, 4)}}
    return {"user_info": {"auth": 1, "status": "Active", "username": "sofia",
                          "exp_date": str(ahora + 23 * 86400), "created_at": str(ahora - 300 * 86400),
                          "max_connections": "2", "active_cons": "1",
                          "allowed_output_formats": ["ts"]}}


# ------------------------------------------------------------------ carátulas
PALETAS = (((13, 27, 62), (236, 120, 98), (250, 205, 150)), ((18, 48, 58), (74, 164, 150), (240, 226, 172)),
           ((46, 20, 66), (186, 92, 158), (252, 190, 170)), ((20, 24, 54), (96, 116, 210), (226, 214, 250)),
           ((58, 26, 24), (214, 108, 60), (250, 216, 150)), ((14, 40, 34), (66, 128, 92), (222, 232, 180)))


def lamina(nombre, w, h, letra=None):
    """Un paisaje sencillo: cielo, astro y cerros, distinto para cada nombre."""
    azar = random.Random(nombre)
    noche, medio, luz = [tuple(c / 255 for c in color) for color in azar.choice(PALETAS)]
    hoja = cairo.ImageSurface(cairo.FORMAT_RGB24, w, h)
    cr = cairo.Context(hoja)
    cielo = cairo.LinearGradient(0, 0, 0, h)
    cielo.add_color_stop_rgb(0, *noche)
    cielo.add_color_stop_rgb(0.62, *medio)
    cielo.add_color_stop_rgb(1, *luz)
    cr.set_source(cielo)
    cr.paint()
    cr.set_source_rgba(*luz, 0.95)
    cr.arc(w * azar.uniform(0.25, 0.75), h * azar.uniform(0.34, 0.48), w * azar.uniform(0.08, 0.17),
           0, 2 * math.pi)
    cr.fill()
    for capa in range(4):
        base, fase = h * (0.55 + capa * 0.11), azar.uniform(0, 6)
        cr.move_to(0, h)
        for x in range(0, w + 8, 8):
            cr.line_to(x, base + math.sin(x / w * (4 + capa) + fase) * h * 0.045
                       + math.sin(x / w * 11 + fase * 2) * h * 0.016)
        cr.line_to(w, h)
        k = 0.75 - capa * 0.22
        cr.set_source_rgb(*(n * (1 - k) + m * k * 0.7 for n, m in zip(noche, medio)))
        cr.fill()
    if letra:
        cr.select_font_face("Geist", cairo.FONT_SLANT_NORMAL, cairo.FONT_WEIGHT_BOLD)
        cr.set_source_rgb(0.98, 0.96, 0.93)
        renglones, tam = letra.split(" ", 1), w * 0.135
        for i, renglon in enumerate(renglones):
            cr.set_font_size(min(tam if i == 0 else tam * 0.62, w * 0.84 / max(1, len(renglon)) * 1.8))
            cr.move_to(w * 0.08, h * (0.13 + i * 0.08))
            cr.show_text(renglon)
    return hoja


def logo(nombre):
    azar = random.Random(nombre)
    hoja = cairo.ImageSurface(cairo.FORMAT_ARGB32, 160, 100)
    cr = cairo.Context(hoja)
    color = azar.choice(((1, 0.55, 0.36), (0.38, 0.72, 1), (0.68, 0.52, 1), (1, 0.77, 0.39),
                         (0.38, 0.88, 0.6), (1, 0.43, 0.69)))
    cr.set_source_rgb(*color)
    figura = azar.randint(0, 2)
    if figura == 0:
        cr.arc(80, 50, 34, 0, 2 * math.pi)
        cr.fill()
        cr.set_source_rgb(0.08, 0.09, 0.18)
        cr.arc(92, 42, 20, 0, 2 * math.pi)
        cr.fill()
    elif figura == 1:
        for i in range(4):
            cr.rectangle(34 + i * 25, 72 - i * 15, 17, 14 + i * 15)
        cr.fill()
    else:
        cr.set_line_width(13)
        cr.move_to(36, 72)
        cr.line_to(66, 28)
        cr.line_to(92, 66)
        cr.line_to(124, 26)
        cr.stroke()
    return hoja


def bajar_imagen(datos):
    nombres = {f"p{r['num']}": r["name"] for r in datos["get_vod_streams"]}
    nombres.update({f"s{r['num']}": r["name"] for r in datos["get_series"]})

    def bajar(url, _limite):
        ident = url.rsplit("/", 1)[1].rsplit(".", 1)[0]
        if ident.startswith("c"):
            hoja = logo(ident)
        elif ident.startswith(("p", "s")):
            hoja = lamina(ident, 400, 600, nombres[ident].rsplit(" (", 1)[0])
        else:
            hoja = lamina(ident, 1280, 720)
        salida = io.BytesIO()
        hoja.write_to_png(salida)
        return salida.getvalue()

    return bajar


def instalar(**cantidades):
    """Cambia el proveedor y las imágenes por los de muestra. Devuelve el catálogo."""
    import carteles
    import servicio
    datos = catalogo(**cantidades)
    servicio.Servicio.pedir = lambda self, accion=None, **op: respuesta(accion, op, datos)
    carteles._bajar = bajar_imagen(datos)
    return datos


def estado(datos):
    """Un cliente que ya lleva tiempo usando la app."""
    ahora = int(time.time())
    progreso = {}
    for i, (n, visto, total) in enumerate(((3, 4520, 6800), (11, 1300, 5900), (26, 5200, 6100))):
        fila = datos["get_vod_streams"][n]
        progreso[f"movie:{fila['stream_id']}"] = {
            "kind": "movie", "row": {k: fila[k] for k in ("name", "stream_id", "container_extension")},
            "seconds": visto, "duration": total, "updated": ahora - i * 9000}
    serie = datos["get_series"][4]
    progreso["episode:2004"] = {"kind": "episode", "row": {
        "name": "Tormenta", "id": "2004", "series_name": serie["name"], "series_id": serie["series_id"],
        "season": "2", "episode_num": 4}, "seconds": 900, "duration": 2860, "updated": ahora - 4000}
    return {"favoritos": ["live:5003", "live:5008", "live:5016", "movie:7", "movie:15", "series:9",
                          "series:21", "movie:40"],
            "recientes": ["live:5024", "live:5011"], "progreso": progreso, "volumen": 90,
            "envivo_cat": "all"}


if __name__ == "__main__":
    print(datetime.now(), {k: len(v) for k, v in catalogo().items()})
