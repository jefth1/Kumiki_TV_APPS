# Diseño de kumikiTV para PC

La misma noche de la app del celular, pensada para una computadora conectada a la tele: se lee a 3 metros y todo se maneja con flechas, Enter y Esc.

## Principios

1. **La escena es la portada.** La bahía con los tres gatos recibe al abrir y se recoge hasta ser la cabecera. No se usa como adorno en ningún otro lado.
2. **Un solo color para actuar.** El lila marca la acción principal y lo que está elegido. Si algo es lila, se puede usar o es donde estás.
3. **El foco se ve de lejos.** Con teclado, lo enfocado se pone color papel con letra oscura. Con ratón no se marca.
4. **Nada brinca.** Lo que carga ocupa su lugar desde antes (siluetas, no ruedas), y al volver se regresa al mismo punto.
5. **Palabras de casa.** «Seguir viendo», «Quedan 38 min», «No pudimos conectar». Sin tecnicismos.

## Color

| Nombre | Valor | Uso |
| --- | --- | --- |
| Fondo | `#0A0C20` | Ventana, reproductor |
| Superficie | `#14172F` | Tarjetas, paneles |
| Realce | `#1F2344` | Botones secundarios, ratón encima |
| Filete | `#343960` | Orillas de tarjetas |
| Papel | `#F6F3EF` | Texto y foco del teclado |
| Suave | `#B9BAD0` | Texto secundario |
| Lila | `#C0ADFF` | Acción principal y selección; encima va el fondo |
| Aviso | `#FFB469` | En vivo, calificaciones |
| Error | `#FF9D94` | Errores y acciones que borran |

Los valores viven al inicio de [`interfaz.css`](interfaz.css). Lo que se dibuja con cairo (`carteles.py`, `escena.py`) y sobre el video (`placa_osd.py`) repite los mismos.

## Letra y medidas

- **Geist** para todo y **Geist Mono** para horas, números de canal y cuentas. Vienen con la app.
- Título de pantalla 40, sección 24, nombre 18, texto 16–17, dato 14–15 (px a 840 de alto).
- Se diseña a **840 px de alto**. En ventanas más altas todo crece junto, hasta 1.6 veces: `medidas.e(px)` en el código y las medidas de la hoja de estilo. La escala cambia con margen para no ir y venir entre dos valores.
- Margen lateral de 40. Por debajo de 740 px de alto la cabecera se hace más baja.

## Movimiento

| Momento | Duración | Qué pasa |
| --- | --- | --- |
| Arranque | 1000 ms + 900 ms | La noche aparece, la marca vuela a la barra y la escena se recoge hasta la cabecera |
| Otra sección | 300 ms | Sale lo anterior, entra lo nuevo desde abajo; la escena no se mueve |
| Otra pestaña | 260 ms | Solo se mueve la lista |
| Abrir o cerrar una ficha | 340 / 320 ms | El cartel viaja de la tarjeta a su lugar, y de regreso |
| Volver del reproductor | 340 ms | Aparece desde el fondo |
| Las colas de los gatos | continuo, 30 cuadros/s | Solo con la ventana activa |

- Primero sale lo viejo y luego entra lo nuevo: nunca se leen dos textos encimados.
- Se animan fotos de las pantallas, no los controles: por eso no se traba aunque haya miles de títulos.
- Si el sistema tiene apagadas las animaciones, los cambios son inmediatos.

## Piezas

- **Barra:** marca, tres secciones, búsqueda, pantalla completa y cuenta. En pantalla completa se conserva.
- **Películas y series:** pestañas (Películas, Series, A medias, Mi lista), categorías a la izquierda y carátulas a la derecha.
- **TV en vivo:** una fila por canal con lo que hay ahora, su avance y lo que sigue.
- **Listas largas** (`virtual.py`): solo existen las tarjetas a la vista y se reutilizan al desplazarse.
- **Reproductor:** pausa en lila; **Audio** y **Subtítulos** con su nombre, no solo un ícono. Se recuerda el idioma elegido.
- **Sobre el video** (placa del canal, lista, número): lo dibuja mpv, porque GTK no puede pintar encima.
- **Íconos** (`iconos.py`): trazo propio de 24 × 24, sin mezclar juegos.

## Lo que no se hace

- Rótulos pequeños encima de los títulos, texto con degradado o franjas de color a un lado de las tarjetas.
- Ruedas de carga a pantalla completa.
- Dos botones lila en el mismo grupo.
- Carátulas de terceros en capturas públicas: se usa el catálogo inventado de `pruebas/muestra.py`.
