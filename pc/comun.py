"""Constantes compartidas de kumikiTV."""
import os
from pathlib import Path

APP = "kumikiTV"
CARPETA = "kumikitv"

ROOT = Path(__file__).resolve().parent
TABS = {"TV en vivo": ("live",), "Películas": ("movie",), "Series": ("series",)}
VERSION = "1.0.0"
# Sube de uno en uno con cada versión publicada: así sabe la app si hay otra más nueva.
CODIGO = 2
VERSIONES = "https://raw.githubusercontent.com/jefth1/Kumiki_TV_APPS/main/pc/version.json"
CACHE_TTL = 6 * 3600


def carpeta_app(base):
    """Carpeta de la app dentro de `base`."""
    return Path(base) / CARPETA


def sin_llavero():
    return bool(os.getenv("KUMIKITV_NO_KEYRING"))
