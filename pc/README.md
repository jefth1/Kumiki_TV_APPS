# kumikiTV para PC

Cliente de escritorio GTK 3 para proveedores IPTV (Xtream Codes), con reproductor integrado basado en mpv.

**Estado: primera versión Beta (v0.1.0-beta)**. Para Windows 10 y 11 de 64 bits hay un instalador; se prueba en cada cambio en Windows Server 2025. En Linux usa GTK 3.24 y X11/XWayland.

## Características

- Conexión a tu cuenta Xtream por HTTPS o importando el proveedor activo de Hypnotix en Linux.
- Vistas de Inicio (destacados, continuar viendo), TV en vivo, Películas, Series y Mi cuenta.
- Búsqueda en todo el catálogo (Ctrl K), filtros por categoría o Mi lista, orden y paginación.
- Fichas de película y serie, con selector de temporada y episodios.
- Reproductor integrado con mpv, controles propios: pausa, seek, volumen, pistas de audio/subtítulos y pantalla completa.
- Favoritos y progreso de reproducción guardados por cuenta en tu equipo.
- Estado y vencimiento de la cuenta consultados al proveedor.
- Aviso de versión nueva; en Windows se descarga y se instala desde la app.
- Caché de catálogo en disco y carátulas con descarga acotada.

## Instalar en Windows

1. Descarga `kumikiTV-…-Windows.exe` de la [versión para PC](https://github.com/jefth1/Kumiki_TV_APPS/releases/tag/pc-v0.1.0-beta) y ábrelo. No pide permiso de administrador ni necesita instalar nada más: ya trae mpv.
2. El instalador todavía no tiene firma digital, así que Windows puede mostrar «Windows protegió su PC». Elige **Más información** y luego **Ejecutar de todas formas**.
3. Abre kumikiTV desde el escritorio o el menú Inicio y entra con tu cuenta.

Cuando haya una versión nueva, la app te avisa: pulsa **Actualizar** y se cierra, se instala y se abre sola, sin perder la sesión, los favoritos ni el progreso. También puedes buscarla en **Mi cuenta**.

## Requisitos para ejecutar el código

- Python 3
- PyGObject (GTK 3)
- pycairo
- requests
- mpv

En Linux suele bastar:

```bash
sudo apt install python3-gi gir1.2-gtk-3.0 python3-cairo python3-requests mpv
```

En Windows se usa [MSYS2](https://www.msys2.org) UCRT64 con esos mismos paquetes y mpv en el `PATH`. `Abrir kumikiTV.cmd` lo reconoce.

## Uso

```bash
python3 reproductor.py
# o, para importar el proveedor activo de Hypnotix:
python3 reproductor.py --hypnotix
```

Conecta tu cuenta desde **Mi cuenta** o importa la de Hypnotix. También acepta `--no-keyring` (o `KUMIKITV_NO_KEYRING=1`) para no guardar la sesión en el llavero.

## Armar el instalador de Windows

GitHub Actions lo arma en cada cambio de `pc/` ([`pc-windows.yml`](../.github/workflows/pc-windows.yml)) y lo prueba instalado en un Windows limpio, con un proveedor inventado: sesión, catálogo, película, pantalla completa y cambio de canal. El instalador queda en los artefactos de cada ejecución.

A mano, en MSYS2 UCRT64 y con [Inno Setup 6](https://jrsoftware.org/isinfo.php):

```bash
pacman -S unzip mingw-w64-ucrt-x86_64-{gtk3,python-gobject,python-cairo,python-requests,adwaita-icon-theme,pyinstaller}
instalador/construir.sh
```

y después, en PowerShell, desde `instalador/`: `ISCC /DVersion="0.1.0 beta" /DArchivo="0.1.0-beta" /DNumero="0.1.0" kumikitv.iss`.

## Publicar una versión

1. Sube `VERSION` y `CODIGO` en `comun.py`, súbelo a `main` y espera a que pasen las pruebas.
2. Descarga el instalador de esa ejecución y publícalo **sin marcarlo como la última versión**, porque ese enlace es el de la app del celular:
   `gh release create pc-vX.Y.Z kumikiTV-X.Y.Z-Windows.exe --latest=false`
3. Cuando quieras que les llegue a los clientes: `./version.sh kumikiTV-X.Y.Z-Windows.exe "Qué cambió"` y sube `version.json` a `main`. Las apps instaladas lo consultan al abrirse y cada 3 horas.

## Estructura

El sistema visual está documentado en [`DESIGN.md`](DESIGN.md).

| Archivo | Contenido |
| --- | --- |
| `reproductor.py` | Ventana principal, navegación, caché, hilos y arranque |
| `vistas.py` | Inicio, catálogos, filtros y búsqueda |
| `detalle.py` | Fichas de película/serie y lista de episodios |
| `cuenta.py` | Acceso, sesión y estado de la cuenta |
| `player.py` | Reproductor integrado y controles |
| `componentes.py` | Componentes de interfaz reutilizables |
| `interfaz.css` | Sistema de diseño y estilos |
| `servicio.py` | Cliente Xtream, EPG y cuenta de Hypnotix |
| `mpv.py` | Control de mpv por IPC JSON |
| `sesion.py` | Sesión en el llavero (libsecret o credenciales de Windows) |
| `actualizador.py` | Aviso, descarga comprobada e instalación de versiones nuevas |
| `sistema_windows.py` | Ventana del video, tubería de mpv y credenciales en Windows |
| `carteles.py` | Carátulas y fondos con caché |
| `util.py` / `comun.py` | Utilidades y constantes compartidas |
| `instalador/` | Receta del paquete y del instalador de Windows |
| `pruebas/` | Proveedor inventado y recorrido de la app en Windows |

## Privacidad

kumikiTV no incluye ningún proveedor ni credenciales: se conecta únicamente a la cuenta que configures. Las claves se guardan en el llavero del sistema; en Windows, en el Administrador de credenciales (o no se guardan con `--no-keyring`), y el progreso/favoritos en el directorio de datos del usuario, sin URLs de streaming ni credenciales.
