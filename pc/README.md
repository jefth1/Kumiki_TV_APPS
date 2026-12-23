# kumikiTV para PC

Cliente de escritorio GTK 3 para proveedores IPTV (Xtream Codes), con reproductor integrado basado en mpv.

**Versión 1.0.0.** Para Windows 10 y 11 de 64 bits hay un instalador; se prueba en cada cambio en Windows Server 2025. En Linux usa GTK 3.24 y X11/XWayland.

<p>
  <img src="capturas/inicio.png" width="49%" alt="Inicio con lo que dejaste a medias y tus canales">
  <img src="capturas/ficha.png" width="49%" alt="Ficha de una serie con sus temporadas">
  <img src="capturas/peliculas.png" width="49%" alt="Películas por categoría">
  <img src="capturas/tv-en-vivo.png" width="49%" alt="TV en vivo con la guía de cada canal">
</p>

Las capturas usan un catálogo inventado.

## Características

- Conexión a tu cuenta Xtream por HTTPS o importando el proveedor activo de Hypnotix en Linux.
- Inicio con lo que dejaste a medias, tus canales y las novedades; TV en vivo con guía; películas y series por categoría, a medias y Mi lista.
- Búsqueda en canales, películas y series a la vez (Ctrl K).
- Fichas con sinopsis, reparto, tráiler, temporadas, capítulos y títulos parecidos.
- Reproductor integrado con mpv: pausa, avance, volumen, audio, subtítulos, siguiente capítulo y pantalla completa. Recuerda el idioma de audio y subtítulos que elijas.
- Todo se puede usar con el ratón o solo con flechas, Enter y Esc.
- Listas de miles de títulos sin páginas: solo existen las tarjetas que se ven.
- Mi lista, Mis canales y el progreso guardados por cuenta en tu equipo.
- Estado y vencimiento de la cuenta consultados al proveedor.
- Aviso de versión nueva; en Windows se descarga y se instala desde la app.
- Caché de catálogo en disco y carátulas con descarga acotada.

## Instalar en Windows

1. Descarga `kumikiTV-…-Windows.exe` de la [versión para PC](https://github.com/jefth1/Kumiki_TV_APPS/releases/tag/pc-v1.0.0) y ábrelo. No pide permiso de administrador ni necesita instalar nada más: ya trae mpv.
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

GitHub Actions lo arma en cada cambio de `pc/` ([`pc-windows.yml`](../.github/workflows/pc-windows.yml)) y lo prueba instalado en un Windows limpio, con un proveedor inventado: sesión, catálogo, película, audio y subtítulos, pantalla completa, cambio de canal y actualización. El instalador queda en los artefactos de cada ejecución.

A mano, en MSYS2 UCRT64 y con [Inno Setup 6](https://jrsoftware.org/isinfo.php):

```bash
pacman -S unzip mingw-w64-ucrt-x86_64-{gtk3,python-gobject,python-cairo,python-requests,adwaita-icon-theme,pyinstaller}
instalador/construir.sh
```

y después, en PowerShell, desde `instalador/`: `ISCC /DVersion="1.0.0" /DArchivo="1.0.0" /DNumero="1.0.0" kumikitv.iss`.

## Probar sin cuenta ni internet

`pruebas/muestra.py` inventa un catálogo de 16 600 títulos con carátulas dibujadas ahí mismo. En Linux, sin abrir ventanas en el escritorio:

```bash
broadwayd :7 &
export GDK_BACKEND=broadway BROADWAY_DISPLAY=:7
python3 pruebas/capturas.py salida/ 1280x840                     # una captura de cada pantalla
python3 pruebas/capturas.py salida/ 1280x840 "peliculas>pelicula" # un cambio, cuadro por cuadro
python3 pruebas/prueba_teclado.py 1920x1080                       # todo con el teclado
python3 pruebas/prueba_arranque.py lento                          # catálogo lento, caído o sin internet
```

## Publicar una versión

1. Sube `VERSION` y `CODIGO` en `comun.py`, súbelo a `main` y espera a que pasen las pruebas.
2. Descarga el instalador de esa ejecución y publícalo **sin marcarlo como la última versión**, porque ese enlace es el de la app del celular:
   `gh release create pc-vX.Y.Z kumikiTV-X.Y.Z-Windows.exe --latest=false`
3. Cuando quieras que les llegue a los clientes: `./version.sh kumikiTV-X.Y.Z-Windows.exe "Qué cambió"` y sube `version.json` a `main`. Las apps instaladas lo consultan al abrirse y cada 3 horas.

## Estructura

El sistema visual está documentado en [`DESIGN.md`](DESIGN.md).

| Archivo | Contenido |
| --- | --- |
| `reproductor.py` | Ventana principal, sesión, navegación y arranque |
| `armazon.py` | Barra, cabecera, bienvenida, cambios de pantalla y foco del teclado |
| `escena.py` | La escena nocturna y la marca |
| `movimiento.py` / `medidas.py` | Curvas y desplazamiento suave / escala de la interfaz |
| `vistas.py` | Inicio, películas y series, y búsqueda |
| `envivo.py` / `zapping.py` | Guía de TV en vivo / cambio de canal sobre el video |
| `placa_osd.py` | Lo que se dibuja encima del video |
| `detalle.py` | Fichas de película y serie, y sus capítulos |
| `catalogo.py` | Catálogo en memoria y en disco |
| `virtual.py` | Listas largas que reutilizan sus tarjetas |
| `cuenta.py` | Acceso, sesión y estado de la cuenta |
| `player.py` | Reproductor integrado y controles |
| `componentes.py` / `iconos.py` | Piezas de interfaz reutilizables / íconos |
| `interfaz.css` | Sistema de diseño y estilos |
| `servicio.py` | Cliente Xtream, EPG y cuenta de Hypnotix |
| `mpv.py` | Control de mpv por IPC JSON |
| `sesion.py` | Sesión en el llavero (libsecret o credenciales de Windows) |
| `actualizador.py` | Aviso, descarga comprobada e instalación de versiones nuevas |
| `sistema_windows.py` | Ventana del video, tubería de mpv y credenciales en Windows |
| `carteles.py` | Carátulas y fondos con caché |
| `util.py` / `comun.py` | Utilidades y constantes compartidas |
| `instalador/` | Receta del paquete y del instalador de Windows |
| `pruebas/` | Catálogo de muestra, capturas, teclado, actualizador y recorrido en Windows |

## Privacidad

kumikiTV no incluye ningún proveedor ni credenciales: se conecta únicamente a la cuenta que configures. Las claves se guardan en el llavero del sistema; en Windows, en el Administrador de credenciales (o no se guardan con `--no-keyring`), y el progreso/favoritos en el directorio de datos del usuario, sin URLs de streaming ni credenciales.
