# kumikiTV para Android

App nativa en Kotlin con Jetpack Compose, Media3 y Coil. La barra inferior cambia entre TV en vivo, Películas y Series. Cada sección conserva su posición al cambiar de pestaña. El icono de cuenta abre la opción de cerrar sesión.

El botón «Categorías» filtra cada pestaña de forma independiente. La selección se mantiene al cambiar de sección y se combina con la búsqueda por nombre o número. Para quitar el filtro, toca la categoría activa y elige «Todas las categorías». Si hay más de ocho grupos, el panel incluye un buscador de categorías.

La escena de arranque y la cabecera usan las ilustraciones de kumikiTV web. Los tiempos de animación y las posiciones de las colas están en `ui/Escena.kt`. La paleta y los pesos de Geist se definen en `ui/Tema.kt`.

Series usa `get_series` para la cuadrícula y la ficha de información. El punto para integrar temporadas y episodios es `FichaSerie` en `ui/Resultados.kt`. El identificador `series_id` corresponde a la serie completa. Para reproducir un episodio se necesita su propio identificador y formato.

    ./gradlew :app:assembleDebug        # APK de prueba en app/build/outputs/apk/debug/
    ./gradlew :app:assembleRapida       # optimizada como la final, firmada como prueba (se instala encima)
    ./gradlew :app:testDebugUnitTest    # pruebas; capturas en app/build/capturas/
    ~/Android/Sdk/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk

- El perfil (icono de cuenta) muestra los días restantes, el vencimiento, las pantallas en uso y la versión. Ver `ui/Perfil.kt`.
- Transmitir a la TV usa Google Cast (Chromecast, Google TV y TVs con Chromecast). Sin servicios de Google el botón no aparece. Ver `ui/Transmision.kt` y `OpcionesTransmision.kt`.
- El catálogo se guarda en el celular (`datos/Cache.kt`) y se renueva por detrás si tiene más de 6 horas. Sin credenciales ni direcciones de video.
- Las colas de los gatos se dibujan a unos 30 cuadros por segundo y se detienen al deslizar o con el video abierto (`LocalAnimar` en `ui/Escena.kt`).
- El SDK está en `~/Android/Sdk` (`local.properties`).
- El botón «Datos» del reproductor muestra los formatos de video y audio.
- Audio que el celular no trae (MP1/MP2 de canales, AC3/E-AC3/TrueHD, DTS): módulo `:ffmpeg`,
  FFmpeg 6.0 propio con licencia LGPL 2.1 (ver `ffmpeg/LEEME.md`). Va en todas las versiones.
- En la TV (Chromecast) se ven películas y series; los canales en vivo no, porque el servidor no
  manda permisos CORS. La app lo explica y deja el canal en el celular.
- Media3 debe tener la misma versión que ese decodificador.
