"""El catálogo: descarga, copia en disco e índices, sin detener nunca la ventana."""
import gzip
import json
import time
from concurrent.futures import ThreadPoolExecutor
from threading import Thread

from gi.repository import GLib

from comun import CACHE_TTL, carpeta_app
from util import VERSION_CACHE, normalizar, orden_value, rating

# Una copia vieja se muestra de inmediato mientras se baja la nueva por detrás.
CACHE_MAXIMA = 14 * 86400
TIPOS = ("live", "movie", "series")
CAMPOS = {
    "name", "num", "stream_id", "series_id", "id", "category_id", "category_ids", "stream_icon",
    "cover", "movie_image", "rating", "rating_5based", "added", "last_modified", "lastModified",
    "releaseDate", "release_date", "year", "genre", "plot", "cast", "director", "backdrop_path",
    "youtube_trailer", "container_extension", "epg_channel_id", "duration",
}
LOTE = 100


class Catalogo:
    """Los títulos y lo que se calcula una sola vez para buscar, filtrar y ordenar."""

    def __init__(self, filas, grupos, ts):
        self.filas, self.grupos, self.ts = filas, grupos, ts
        self.nombres = {k: [normalizar(r.get("name")) for r in filas[k]] for k in TIPOS}
        self.por_categoria = {}
        for tipo in TIPOS:
            cajon = self.por_categoria[tipo] = {}
            for fila in filas[tipo]:
                ids = {str(fila.get("category_id"))}
                ids.update(str(x) for x in fila.get("category_ids") or [])
                for cid in ids:
                    cajon.setdefault(cid, []).append(fila)
        self._orden = {}
        for tipo in ("movie", "series"):
            self.ordenadas(tipo, 0)

    def ordenadas(self, tipo, orden):
        """Todo el tipo ordenado: 0 recientes, 1 alfabético, 2 mejor valoradas."""
        listas = self._orden.get((tipo, orden))
        if listas is None:
            filas = self.filas[tipo]
            if orden == 1:
                pares = sorted(zip(self.nombres[tipo], range(len(filas))))
                listas = [filas[i] for _, i in pares]
            elif orden == 2:
                listas = sorted(filas, key=rating, reverse=True)
            else:
                listas = sorted(filas, key=orden_value, reverse=True)
            self._orden[(tipo, orden)] = listas
        return listas

    def filtrar(self, tipo, categoria, orden):
        listas = self.ordenadas(tipo, orden)
        if categoria in (None, "all"):
            return listas
        de_aqui = {id(f) for f in self.por_categoria[tipo].get(str(categoria), ())}
        return [f for f in listas if id(f) in de_aqui]

    def buscar(self, consulta):
        """Primero lo que empieza igual que lo escrito; luego, lo más reciente."""
        objetivo = normalizar(consulta)
        palabras = objetivo.split()
        hallados = {k: [] for k in TIPOS}
        if not palabras:
            return hallados
        for tipo in TIPOS:
            en_vivo = tipo == "live"
            pares = [(not nombre.startswith(objetivo), 0 if en_vivo else -orden_value(fila), n)
                     for n, (fila, nombre) in enumerate(zip(self.filas[tipo], self.nombres[tipo]))
                     if all(p in nombre for p in palabras)
                     or (en_vivo and str(fila.get("num")) == consulta)]
            hallados[tipo] = [self.filas[tipo][n] for _, _, n in sorted(pares)]
        return hallados


def leer(archivo):
    """La copia en disco, renglón por renglón para no acaparar el intérprete."""
    try:
        with gzip.open(archivo, "rt", encoding="utf-8") as entrada:
            cabeza = json.loads(entrada.readline())
            if cabeza.get("version") != VERSION_CACHE:
                return None
            ts = float(cabeza["ts"])
            if not 0 <= time.time() - ts <= CACHE_MAXIMA:
                return None
            filas = {k: [] for k in TIPOS}
            for renglon in entrada:
                tipo, lote = json.loads(renglon)
                filas[tipo].extend(lote)
            if {k: len(v) for k, v in filas.items()} != cabeza["cuantos"]:
                return None
            return Catalogo(filas, cabeza["grupos"], ts)
    except (OSError, ValueError, EOFError, KeyError, TypeError, AttributeError):
        return None


def guardar(archivo, catalogo):
    try:
        archivo.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
        temporal = archivo.with_suffix(".tmp")
        with gzip.open(temporal, "wt", encoding="utf-8", compresslevel=3) as salida:
            salida.write(json.dumps({
                "version": VERSION_CACHE, "ts": catalogo.ts, "grupos": catalogo.grupos,
                "cuantos": {k: len(v) for k, v in catalogo.filas.items()}}) + "\n")
            for tipo, filas in catalogo.filas.items():
                for i in range(0, len(filas), LOTE):
                    salida.write(json.dumps([tipo, filas[i:i + LOTE]], ensure_ascii=False) + "\n")
        temporal.replace(archivo)
    except (OSError, ValueError, TypeError):
        pass


def bajar(api):
    acciones = {"live": ("get_live_streams", "get_live_categories"),
                "movie": ("get_vod_streams", "get_vod_categories"),
                "series": ("get_series", "get_series_categories")}
    with ThreadPoolExecutor(max_workers=6) as pool:
        listas = {k: pool.submit(api.pedir, a) for k, (a, _) in acciones.items()}
        categorias = {k: pool.submit(api.pedir, c) for k, (_, c) in acciones.items()}
        filas, grupos = {}, {}
        for tipo, trabajo in listas.items():
            datos = trabajo.result()
            if not isinstance(datos, list):
                raise ValueError("El proveedor no entregó el catálogo completo.")
            filas[tipo] = [{c: v for c, v in fila.items() if c in CAMPOS and v not in (None, "")}
                           for fila in datos
                           if isinstance(fila, dict) and str(fila.get("name") or "").strip()]
        for tipo, trabajo in categorias.items():
            try:
                grupos[tipo] = {str(c["category_id"]): str(c["category_name"])
                                for c in trabajo.result()
                                if isinstance(c, dict) and c.get("category_id") is not None}
            except Exception:  # noqa: BLE001
                grupos[tipo] = {}
    return Catalogo(filas, grupos, time.time())


class CatalogoMixin:
    def _cachefile(self):
        return carpeta_app(GLib.get_user_cache_dir()) / (self._identidad() + "-catalogo.json.gz")

    def _olvidar_catalogo(self):
        self.catalogo = None
        self.rows, self.groups = {}, {}
        self.catalogo_cargado = self.catalogo_cargando = False
        self.catalogo_error = None
        self._catalogo_callbacks = []
        self.series_cache.clear()
        self.movie_cache.clear()

    def _asegurar_catalogo(self, callback=None, force=False):
        """Llama a callback cuando ya hay catálogo (o cuando ya se sabe que falló)."""
        if callback:
            self._catalogo_callbacks.append(callback)
        if self.catalogo_cargado and not force:
            self._flush_catalogo()
            return
        if self.catalogo_cargando:
            return
        self.catalogo_cargando = True
        self.catalogo_error = None
        api, archivo = self.api, self._cachefile()

        def avisar(fn, *datos):
            GLib.idle_add(lambda: api is self.api and fn(*datos) and False)

        def trabajo():
            copia = None if force else leer(archivo)
            if copia:
                avisar(self._catalogo_ok, copia, time.time() - copia.ts > CACHE_TTL)
                if time.time() - copia.ts <= CACHE_TTL:
                    return
            try:
                nuevo = bajar(api)
            except Exception as error:  # noqa: BLE001
                if not copia:
                    avisar(self._catalogo_fallo, str(error) if isinstance(error, ValueError)
                           else "No se pudo conectar con el proveedor.")
                return
            avisar(self._catalogo_ok, nuevo, False)
            guardar(archivo, nuevo)

        Thread(target=trabajo, daemon=True).start()

    def _flush_catalogo(self):
        pendientes, self._catalogo_callbacks = self._catalogo_callbacks, []
        for callback in pendientes:
            callback()

    def _catalogo_ok(self, catalogo, viene_otro):
        """`viene_otro`: es una copia vieja y la nueva ya se está bajando."""
        habia = self.catalogo_cargado
        self.catalogo = catalogo
        self.rows, self.groups = catalogo.filas, catalogo.grupos
        self.catalogo_ts = catalogo.ts
        self.catalogo_cargado = True
        self.catalogo_cargando = viene_otro
        self.catalogo_error = None
        if self._catalogo_callbacks:
            self._flush_catalogo()
        else:
            self._refrescar_vista(suave=not habia)

    def _catalogo_fallo(self, mensaje):
        self.catalogo_cargando = False
        self.catalogo_error = mensaje
        if self._catalogo_callbacks:
            self._flush_catalogo()
        else:
            self._refrescar_vista(suave=True)

    def _recargar_catalogo(self):
        self.series_cache.clear()
        self.movie_cache.clear()
        if self.catalogo_error:
            self._olvidar_catalogo()
            self._asegurar_catalogo(force=True)
            self._refrescar_vista(suave=True)
            return
        self._notificar("Actualizando catálogo…")

        def listo():
            if self.catalogo_error:
                self.catalogo_error = None      # sigue sirviendo el que ya estaba
                self._notificar("No se pudo actualizar. Revisa tu internet.", "error")
                return
            self._notificar("Catálogo actualizado", "check")
            self._refrescar_vista()

        self._asegurar_catalogo(force=True, callback=listo)
