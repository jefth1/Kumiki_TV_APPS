# kumikiTV para Android

App nativa en Kotlin con Jetpack Compose, Media3 y Coil, para Android 7 o más nuevo. El mismo APK sirve para celulares y para teles con Android TV o Google TV: detecta dónde está y cambia de interfaz.

## Qué hace

- **Inicio**: «Seguir viendo» con lo que quedó a medias, canales recientes, películas nuevas y series con novedades.
- **TV en vivo**: todos los canales, con búsqueda por nombre o número y filtro por categoría.
- **Películas y series**: una sola sección con las pestañas Películas, Series y «A medias».
- **Ficha**: al tocar un título se abre su descripción, calificación, género, duración, reparto y tráiler. Desde ahí se ve, se continúa o se empieza de nuevo. En las series también están las temporadas y los capítulos.
- **Ver en la TV**: películas y series se mandan a un Chromecast, Google TV o una TV con Chromecast.

### En la tele

Todo se maneja con el control remoto. En canales, arriba y abajo (o CH+ y CH−) cambian de canal, los números van directo a uno y OK abre audio y subtítulos. En películas y series, izquierda y derecha adelantan o atrasan, OK pausa y abajo abre las opciones.

Todavía no se ha probado en una tele real.

## Compilar y probar

Necesita JDK 21 y el SDK de Android (su ruta va en `local.properties`).

    ./gradlew :app:assembleDebug        # APK de prueba en app/build/outputs/apk/debug/
    ./gradlew :app:assembleRapida       # optimizada como la final, firmada como prueba
    ./gradlew :app:testDebugUnitTest    # pruebas; capturas en app/build/capturas/
    ./gradlew :app:assembleRelease      # la oficial, firmada (ver abajo)

Las versiones de prueba se instalan aparte de la oficial: su identificador es `tv.kumikitv.app.prueba`.

## Publicar una versión

1. Sube `versionCode` y `versionName` en `app/build.gradle.kts`.
2. Ten listo `keystore.properties` en esta carpeta, con `archivo`, `clave` y `alias`. Ni ese archivo ni la llave van en el repositorio.
3. Corre las pruebas y `./gradlew :app:assembleRelease`.
4. Crea la etiqueta `movil-vX.Y.Z` y adjunta el APK a la versión en GitHub.
5. Cuando quieras que les llegue a los clientes: `./version.sh kumikiTV-X.Y.Z.apk "Qué cambió"` y sube `version.json` a `main`. Las apps instaladas (1.1.0 o más nueva) lo consultan al abrirse, descargan la versión por Wi-Fi y muestran el aviso. Android siempre pide confirmar.

Todas las versiones deben firmarse con la misma llave. Si cambia o se pierde, Android no deja actualizar la app ya instalada.

## Dónde está cada cosa

Todo parte de `app/src/main/kotlin/tv/kumikitv/app/`.

| Archivo | Qué contiene |
| --- | --- |
| `Modelo.kt` | Estado de la app: secciones, fichas, tráiler y qué se está viendo |
| `Reproduccion.kt` | Reproductor. Guarda el avance cada 5 segundos, al pausar y al salir |
| `datos/Proveedor.kt` | Consultas a Xtream Codes: catálogos, fichas y capítulos |
| `datos/Historial.kt` | «Seguir viendo» y canales recientes, por cuenta y solo en el celular |
| `datos/Cache.kt` | Catálogo guardado; se renueva por detrás después de 6 horas |
| `ui/Inicio.kt`, `ui/Cine.kt`, `ui/Catalogo.kt` | Las tres secciones |
| `ui/Ficha.kt`, `ui/Trailer.kt` | Ficha de películas y series, y reproductor del tráiler |
| `ui/Transmision.kt` | Ver en la TV desde el celular |
| `Aparato.kt`, `ui/tele/` | Detección de tele e interfaz para control remoto. Todo lo elegible pasa por `Enfocable` (`Foco.kt`) |
| `ui/Escena.kt`, `ui/Tema.kt` | Ilustración de los gatos, colores y tipografía |

## Detalles que conviene saber

- **Canales en la TV**: transmitirlos está oculto, no borrado, porque el servidor no manda los permisos (CORS) que pide el Chromecast. Cuando los tenga, cambia `CANALES_EN_TV` a `true` en `ui/Transmision.kt`.
- **Dos reproductores**: los canales usan uno propio que nunca va a la TV. Así, abrir un canal en el celular no corta la película que está en la tele.
- **Visto**: un título cuenta como visto al llegar al 93 %. En las series, «Seguir viendo» pasa al siguiente capítulo.
- **Quitar de Seguir viendo** solo lo oculta de la lista; el avance sigue en su ficha.
- **Tráiler**: depende de que el catálogo lo incluya. Si no, la ficha ofrece buscarlo en YouTube.
- **Privacidad**: ni el catálogo guardado ni el historial contienen la contraseña o direcciones de video. No escribas direcciones de video en los registros, porque llevan la contraseña de la cuenta.
- **Audio**: los formatos que el celular no trae (MP1/MP2, AC3, E-AC3, TrueHD y DTS) usan el módulo `:ffmpeg`, FFmpeg 6.0 con licencia LGPL 2.1. Media3 debe tener la misma versión que ese módulo. Ver [`ffmpeg/LEEME.md`](ffmpeg/LEEME.md).
