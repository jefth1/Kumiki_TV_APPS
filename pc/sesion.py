"""Sesión recordada en el llavero del sistema (libsecret), nunca en texto plano."""
import json

from comun import APP, sin_llavero

_DISPONIBLE = False
_SCHEMA = None
_ATRIBUTOS = {"app": "kumikitv"}
try:
    import gi
    gi.require_version("Secret", "1")
    from gi.repository import Secret
    _SCHEMA = Secret.Schema.new(
        "tv.kumikitv.Sesion",
        Secret.SchemaFlags.NONE,
        {"app": Secret.SchemaAttributeType.STRING},
    )
    _DISPONIBLE = True
except (ImportError, ValueError, AttributeError):
    Secret = None


def disponible():
    return _DISPONIBLE and not sin_llavero()


def guardar(servidor, usuario, clave):
    if not disponible():
        return False
    try:
        datos = json.dumps({"servidor": servidor, "usuario": usuario, "clave": clave})
        return bool(Secret.password_store_sync(
            _SCHEMA, _ATRIBUTOS, Secret.COLLECTION_DEFAULT,
            f"{APP} · sesión del proveedor", datos, None,
        ))
    except Exception:
        return False


def _leer(schema, atributos):
    datos = Secret.password_lookup_sync(schema, atributos, None)
    if not datos:
        return None
    valor = json.loads(datos)
    if not isinstance(valor, dict):
        return None
    if not all(valor.get(campo) for campo in ("servidor", "usuario", "clave")):
        return None
    return valor


def cargar():
    if not disponible():
        return None
    try:
        return _leer(_SCHEMA, _ATRIBUTOS)
    except Exception:
        return None


def borrar():
    if not disponible():
        return False
    try:
        return bool(Secret.password_clear_sync(_SCHEMA, _ATRIBUTOS, None))
    except Exception:
        return False
