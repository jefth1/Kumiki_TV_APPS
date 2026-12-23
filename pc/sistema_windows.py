"""Lo que en Windows funciona distinto: ventana del vídeo, control de mpv y credenciales."""
import ctypes
import _winapi
from ctypes import wintypes

GENERICO_LEER_ESCRIBIR = 0x80000000 | 0x40000000
SOLAPADO = 0x40000000  # FILE_FLAG_OVERLAPPED: permite esperar con límite de tiempo


# ---------------------------------------------------------------- ventana del vídeo
def hwnd(ventana):
    """Identificador nativo (HWND) de una ventana de GDK, para incrustar mpv."""
    if not ventana.ensure_native():
        return None
    puntero = ctypes.pythonapi.PyCapsule_GetPointer
    puntero.restype = ctypes.c_void_p
    puntero.argtypes = [ctypes.py_object, ctypes.c_char_p]
    obtener = ctypes.CDLL("libgdk-3-0.dll").gdk_win32_window_get_handle
    obtener.restype = ctypes.c_void_p
    obtener.argtypes = [ctypes.c_void_p]
    return obtener(puntero(ventana.__gpointer__, None)) or None


# ---------------------------------------------------------------- control de mpv
def tuberia_lista(ruta, ms=1):
    """Indica si mpv ya abrió su tubería (sin conectarse a ella)."""
    try:
        _winapi.WaitNamedPipe(ruta, ms)
        return True
    except OSError:
        return False


class Tuberia:
    """Tubería con nombre de mpv, con la parte de la interfaz de socket que usa mpv.py."""

    def __init__(self, ruta, espera=0.45):
        self._ms = int(espera * 1000)
        self._resto = b""
        _winapi.WaitNamedPipe(ruta, self._ms)
        self._mango = _winapi.CreateFile(ruta, GENERICO_LEER_ESCRIBIR, 0, _winapi.NULL,
                                         _winapi.OPEN_EXISTING, SOLAPADO, _winapi.NULL)

    def __enter__(self):
        return self

    def __exit__(self, *_):
        self.close()

    def close(self):
        if self._mango is not None:
            _winapi.CloseHandle(self._mango)
            self._mango = None

    def _terminar(self, operacion, error):
        if error == _winapi.ERROR_IO_PENDING:
            if (_winapi.WaitForMultipleObjects([operacion.event], False, self._ms)
                    != _winapi.WAIT_OBJECT_0):
                operacion.cancel()
                operacion.GetOverlappedResult(True)
                raise TimeoutError("mpv no respondió a tiempo")
        return operacion.GetOverlappedResult(True)[0]

    def sendall(self, datos):
        while datos:
            escritos = self._terminar(*_winapi.WriteFile(self._mango, datos, overlapped=True))
            datos = datos[escritos:]

    def makefile(self, _modo):
        return self

    def readline(self):
        while b"\n" not in self._resto:
            operacion, error = _winapi.ReadFile(self._mango, 65536, overlapped=True)
            leidos = self._terminar(operacion, error)
            if not leidos:
                break
            self._resto += operacion.getbuffer()[:leidos]
        linea, salto, self._resto = self._resto.partition(b"\n")
        return linea + salto


# ---------------------------------------------------------------- credenciales
CRED_GENERICA = 1
CRED_EN_ESTE_EQUIPO = 2


class _Credencial(ctypes.Structure):
    _fields_ = [
        ("Flags", wintypes.DWORD), ("Type", wintypes.DWORD),
        ("TargetName", wintypes.LPWSTR), ("Comment", wintypes.LPWSTR),
        ("LastWritten", wintypes.FILETIME), ("CredentialBlobSize", wintypes.DWORD),
        ("CredentialBlob", ctypes.c_void_p), ("Persist", wintypes.DWORD),
        ("AttributeCount", wintypes.DWORD), ("Attributes", ctypes.c_void_p),
        ("TargetAlias", wintypes.LPWSTR), ("UserName", wintypes.LPWSTR),
    ]


_advapi = ctypes.WinDLL("advapi32", use_last_error=True)
_advapi.CredWriteW.argtypes = [ctypes.POINTER(_Credencial), wintypes.DWORD]
_advapi.CredReadW.argtypes = [wintypes.LPCWSTR, wintypes.DWORD, wintypes.DWORD,
                              ctypes.POINTER(ctypes.POINTER(_Credencial))]
_advapi.CredDeleteW.argtypes = [wintypes.LPCWSTR, wintypes.DWORD, wintypes.DWORD]
_advapi.CredFree.argtypes = [ctypes.c_void_p]
_advapi.CredFree.restype = None


def credencial_guardar(nombre, usuario, texto):
    """Guarda `texto` en el Administrador de credenciales de Windows."""
    datos = texto.encode("utf-8")
    bufer = ctypes.create_string_buffer(datos, len(datos))
    cred = _Credencial(Type=CRED_GENERICA, TargetName=nombre, UserName=usuario,
                       CredentialBlobSize=len(datos),
                       CredentialBlob=ctypes.cast(bufer, ctypes.c_void_p),
                       Persist=CRED_EN_ESTE_EQUIPO)
    return bool(_advapi.CredWriteW(ctypes.byref(cred), 0))


def credencial_leer(nombre):
    puntero = ctypes.POINTER(_Credencial)()
    if not _advapi.CredReadW(nombre, CRED_GENERICA, 0, ctypes.byref(puntero)):
        return None
    try:
        cred = puntero.contents
        return ctypes.string_at(cred.CredentialBlob, cred.CredentialBlobSize).decode("utf-8")
    finally:
        _advapi.CredFree(puntero)


def credencial_borrar(nombre):
    return bool(_advapi.CredDeleteW(nombre, CRED_GENERICA, 0))
