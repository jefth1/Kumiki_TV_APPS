# kumikiTV · Aplicaciones

Las aplicaciones de kumikiTV para ver TV en vivo, películas y series con tu cuenta, cada una en su carpeta.

| Dónde se ve | Carpeta | Estado |
| --- | --- | --- |
| Celular Android | [`movil/`](movil/) | **1.1.0** · [Descargar](https://github.com/jefth1/Kumiki_TV_APPS/releases/latest) |
| PC con Windows | [`pc/`](pc/) | **1.0.0** · [Descargar](https://github.com/jefth1/Kumiki_TV_APPS/releases/tag/pc-v1.0.0) |
| PC con Linux | [`pc/`](pc/) | 1.0.0, desde el código: [cómo usarla](pc/README.md) |
| Tele o caja con Android TV | [`movil/`](movil/) | En pruebas: es la misma app, falta probarla en teles reales |
| Smart TV Samsung y LG | [`smart-tv/`](smart-tv/) | Por hacer |

<p>
  <img src="movil/capturas/inicio.png" width="24%" alt="Inicio con lo que estabas viendo">
  <img src="movil/capturas/ficha.png" width="24%" alt="Ficha de una película con calificación y tráiler">
  <img src="movil/capturas/peliculas.png" width="24%" alt="Películas y series">
  <img src="movil/capturas/tv-en-vivo.png" width="24%" alt="TV en vivo">
</p>

<p>
  <img src="pc/capturas/inicio.png" width="49%" alt="kumikiTV en la computadora: Inicio">
  <img src="pc/capturas/ficha.png" width="49%" alt="kumikiTV en la computadora: ficha de una serie">
</p>

Las capturas usan un catálogo inventado. Las aplicaciones no incluyen canales, películas ni cuentas: se entra con los datos de una cuenta compatible con Xtream Codes.

## Instalar en el celular

1. Desde el celular, abre [la última versión](https://github.com/jefth1/Kumiki_TV_APPS/releases/latest) y descarga el archivo `.apk`.
2. Ábrelo. Si Android lo pide, permite instalar aplicaciones desde tu navegador.
3. Entra con el servidor, el usuario y la contraseña de tu cuenta.

Necesita Android 7 o más nuevo. Desde la 1.1.0, la app avisa cuando hay una versión nueva y la instala encima, sin perder la sesión ni lo que estabas viendo.

## Cómo está organizado

```text
movil/      App para celular y Android TV: Kotlin, Jetpack Compose y Media3
pc/         App de escritorio: Python, GTK 3 y mpv
smart-tv/   Apps para Samsung (Tizen) y LG (webOS)
```

Cada carpeta es un proyecto independiente y explica en su `README.md` cómo compilarlo y probarlo. Las versiones se etiquetan por aplicación: `movil-v1.0.0`, `pc-v…`.

## Componentes de terceros

- [mpv](https://mpv.io), con licencia GPL, y GTK 3 con sus bibliotecas (instalador de Windows). Detalle en [`pc/instalador/licencias/`](pc/instalador/licencias/).
- [FFmpeg](https://ffmpeg.org), solo audio, con licencia LGPL 2.1 (app móvil). Cómo recompilarlo o reemplazarlo: [`movil/ffmpeg/LEEME.md`](movil/ffmpeg/LEEME.md).
- [AndroidX Media3](https://github.com/androidx/media), con licencia Apache 2.0 (app móvil).
- Tipografías Geist y Geist Mono, con licencia SIL Open Font License.

Los textos completos están en [`movil/licencias/`](movil/licencias/) y [`pc/fuentes/`](pc/fuentes/).
