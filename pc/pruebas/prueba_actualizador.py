"""Reglas del aviso de versión nueva, sin internet: python3 pruebas/prueba_actualizador.py"""
import hashlib
import json
import sys
import tempfile
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import Thread

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
import gi  # noqa: E402
gi.require_version("Gtk", "3.0")
import actualizador as act  # noqa: E402

EXE = b"instalador" * 5000
RUTAS = {}


class Manejador(BaseHTTPRequestHandler):
    def do_GET(self):
        datos = RUTAS.get(self.path)
        self.send_response(200 if datos is not None else 404)
        self.end_headers()
        self.wfile.write(datos or b"")

    def log_message(self, *_):
        pass


class Pruebas(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.servidor = ThreadingHTTPServer(("127.0.0.1", 0), Manejador)
        cls.base = f"http://127.0.0.1:{cls.servidor.server_port}"
        Thread(target=cls.servidor.serve_forever, daemon=True).start()

    @classmethod
    def tearDownClass(cls):
        cls.servidor.shutdown()
        cls.servidor.server_close()

    def setUp(self):
        self.temporal = tempfile.TemporaryDirectory()
        self.carpeta = Path(self.temporal.name) / "actualizacion"
        self.addCleanup(self.temporal.cleanup)
        RUTAS.clear()
        RUTAS["/x.exe"] = EXE

    def aviso(self, **cambios):
        datos = dict(codigo=5, nombre="0.5", novedades=["Algo"], archivo="https://x.test/x.exe",
                     sha256=hashlib.sha256(EXE).hexdigest(), tamano=len(EXE))
        datos.update(cambios)
        RUTAS["/version.json"] = json.dumps(datos).encode()
        return self.base + "/version.json"

    def version(self, **cambios):
        return dict(act.consultar(self.aviso(), 1), archivo=self.base + "/x.exe", **cambios)

    def test_solo_avisa_si_es_mas_nueva(self):
        self.assertEqual(act.consultar(self.aviso(), 4)["nombre"], "0.5")
        self.assertIsNone(act.consultar(self.aviso(), 5))
        self.assertIsNone(act.consultar(self.aviso(), 6))

    def test_aviso_que_no_sirve(self):
        for malo in (self.aviso(archivo="http://x.test/x.exe"), self.base + "/no-existe"):
            with self.assertRaises(Exception):
                act.consultar(malo, 1)
        RUTAS["/version.json"] = b" " * (act.MAXIMO_AVISO + 1)
        with self.assertRaises(ValueError):
            act.consultar(self.base + "/version.json", 1)

    def test_descarga_buena(self):
        avances = []
        version = self.version()
        act.bajar(self.carpeta, version, avances.append)
        self.assertTrue(act.comprobada(self.carpeta, version))
        self.assertEqual(avances[-1], 1)
        act.limpiar(self.carpeta, version)
        self.assertTrue(act.comprobada(self.carpeta, version))
        act.limpiar(self.carpeta)
        self.assertEqual(list(self.carpeta.iterdir()), [])

    def test_descarga_alterada_o_mas_grande_no_queda(self):
        for cambios in ({"sha256": "0" * 64}, {"tamano": 10}):
            with self.assertRaises(ValueError):
                act.bajar(self.carpeta, self.version(**cambios))
            self.assertEqual(list(self.carpeta.iterdir()), [])


if __name__ == "__main__":
    unittest.main()
