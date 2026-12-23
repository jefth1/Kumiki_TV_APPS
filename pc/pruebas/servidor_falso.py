"""Proveedor Xtream inventado, por HTTPS, para probar la app sin una cuenta real."""
import json
import ssl
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import Thread
from urllib.parse import parse_qs, urlsplit

PUERTO = 8443
BASE = f"https://localhost:{PUERTO}"
USUARIO, CLAVE = "prueba", "clave-ñ-1"
archivos = {}  # ruta → función que devuelve su contenido


def _catalogo():
    cartel = BASE + "/cartel.jpg"
    ahora = int(time.time())
    return {
        "get_live_categories": [{"category_id": "1", "category_name": "MEXICO"}],
        "get_vod_categories": [{"category_id": "2", "category_name": "VOD - ACCION"}],
        "get_series_categories": [{"category_id": "3", "category_name": "SERIES - COMEDIA"}],
        "get_live_streams": [
            {"num": n, "name": f"Canal de prueba {n}", "stream_id": 100 + n,
             "category_id": "1", "epg_channel_id": f"c{n}"} for n in range(1, 9)],
        "get_vod_streams": [
            {"num": n, "name": f"Película de prueba {n} (2026)", "stream_id": n,
             "container_extension": "mkv", "category_id": "2", "rating": "8.1",
             "added": str(ahora - n), "stream_icon": cartel} for n in range(1, 13)],
        "get_series": [
            {"num": n, "name": f"Serie de prueba {n}", "series_id": n, "category_id": "3",
             "cover": cartel, "last_modified": str(ahora - n)} for n in range(1, 9)],
        "get_short_epg": {"epg_listings": [
            {"title": "Noticias de la mañana", "start_timestamp": ahora - 900,
             "stop_timestamp": ahora + 900},
            {"title": "Fútbol", "start_timestamp": ahora + 900, "stop_timestamp": ahora + 4500}]},
        "get_vod_info": {"info": {"plot": "Una película inventada.", "duration": "00:01:30"}},
        "get_series_info": {"info": {"plot": "Una serie inventada."}, "episodes": {
            "1": [{"id": str(500 + n), "episode_num": n, "title": f"Capítulo de prueba {n}",
                   "container_extension": "mkv", "info": {"duration_secs": 1500}}
                  for n in range(1, 5)]}},
        None: {"user_info": {"auth": 1, "status": "Active", "username": USUARIO,
                             "exp_date": str(ahora + 30 * 86400),
                             "allowed_output_formats": ["ts"]}},
    }


def iniciar(medios, cert, llave):
    """Arranca el servidor en un hilo; devuelve la lista de rutas pedidas."""
    medios, pedidos = Path(medios), []

    class Manejador(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"

        def log_message(self, *_):
            pass

        def _enviar(self, datos, tipo, codigo=200, extra=()):
            self.send_response(codigo)
            self.send_header("Content-Type", tipo)
            self.send_header("Content-Length", str(len(datos)))
            for nombre, valor in extra:
                self.send_header(nombre, valor)
            self.end_headers()
            if self.command == "GET":
                self.wfile.write(datos)

        def do_GET(self):
            url = urlsplit(self.path)
            q = {k: v[0] for k, v in parse_qs(url.query).items()}
            pedidos.append(q.get("action") or url.path)
            try:
                if url.path == "/player_api.php":
                    if (q.get("username"), q.get("password")) != (USUARIO, CLAVE):
                        return self._enviar(b"{}", "application/json", 401)
                    datos = _catalogo().get(q.get("action"), [])
                    return self._enviar(json.dumps(datos).encode(), "application/json")
                if url.path in archivos:
                    return self._enviar(archivos[url.path](), "application/octet-stream")
                if url.path == "/cartel.jpg":
                    return self._enviar((medios / "cartel.jpg").read_bytes(), "image/jpeg")
                if url.path.startswith("/movie/"):
                    return self._medio(medios / "pelicula.mkv", "video/x-matroska")
                if url.path.startswith("/live/"):
                    numero = 1 if url.path.endswith("/101.ts") else 2
                    return self._medio(medios / f"canal{numero}.ts", "video/mp2t")
                return self._enviar(b"", "text/plain", 404)
            except (ConnectionError, ssl.SSLError):
                self.close_connection = True

        do_HEAD = do_GET

        def _medio(self, ruta, tipo):
            datos = ruta.read_bytes()
            rango = self.headers.get("Range", "")
            if not rango.startswith("bytes="):
                return self._enviar(datos, tipo, extra=[("Accept-Ranges", "bytes")])
            inicio, _, fin = rango[6:].partition("-")
            inicio, fin = int(inicio or 0), int(fin or len(datos) - 1)
            return self._enviar(datos[inicio:fin + 1], tipo, 206, [
                ("Accept-Ranges", "bytes"),
                ("Content-Range", f"bytes {inicio}-{fin}/{len(datos)}")])

    servidor = ThreadingHTTPServer(("127.0.0.1", PUERTO), Manejador)
    contexto = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    contexto.load_cert_chain(cert, llave)
    servidor.socket = contexto.wrap_socket(servidor.socket, server_side=True)
    Thread(target=servidor.serve_forever, daemon=True).start()
    return pedidos
