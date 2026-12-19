---
name: kumikiTV
description: Televisión en vivo para la sala, impresa como un pliego de tinta.
colors:
  tinta: "#141517"
  tinta-honda: "#0f1012"
  pliego: "#1a1b1e"
  pliego-alto: "#212226"
  filete: "#34363a"
  filete-suave: "#27282b"
  papel: "#efeeea"
  papel-tenue: "#b8b6b1"
  papel-apagado: "#8e8c88"
  lila-sello: "#dcddf3"
  lila-hondo: "#2b2c3a"
  haku: "#d97a3a"
  kumi: "#a9acb0"
  suki: "#f0d9b5"
  deriva-calida: "#2a2118"
  deriva-fria: "#17231d"
  negro-video: "#000000"
  exito: "#6fcf97"
  aviso: "#f2c14e"
  peligro: "#eb5757"
typography:
  display:
    fontFamily: "Geist, Noto Sans, sans-serif"
    fontSize: "46px"
    fontWeight: 400
    lineHeight: 1.1
    letterSpacing: "-0.02em"
  headline:
    fontFamily: "Geist, Noto Sans, sans-serif"
    fontSize: "22px"
    fontWeight: 500
    lineHeight: 1.25
  body:
    fontFamily: "Geist, Noto Sans, sans-serif"
    fontSize: "22px"
    fontWeight: 400
    lineHeight: 1.3
  body-secundario:
    fontFamily: "Geist, Noto Sans, sans-serif"
    fontSize: "18px"
    fontWeight: 400
    lineHeight: 1.3
  title:
    fontFamily: "Geist, Noto Sans, sans-serif"
    fontSize: "20px"
    fontWeight: 400
    lineHeight: 1.2
  label:
    fontFamily: "Geist, Noto Sans, sans-serif"
    fontSize: "18px"
    fontWeight: 600
    lineHeight: 1.2
  numero:
    fontFamily: "Geist Mono, monospace"
    fontSize: "22px"
    fontWeight: 500
    lineHeight: 1.2
    fontFeature: "\"tnum\""
  reloj:
    fontFamily: "Geist Mono, monospace"
    fontSize: "26px"
    fontWeight: 500
    lineHeight: 1.2
    fontFeature: "\"tnum\""
rounded:
  ninguno: "0px"
  circulo: "99px"
spacing:
  xs: "4px"
  sm: "8px"
  md: "18px"
  lg: "24px"
  fila: "88px"
components:
  button-primary:
    backgroundColor: "{colors.papel}"
    textColor: "{colors.tinta}"
    rounded: "{rounded.ninguno}"
    padding: "9px 17px"
  button-secondary:
    backgroundColor: "{colors.pliego-alto}"
    textColor: "{colors.papel}"
    rounded: "{rounded.ninguno}"
    padding: "8px 13px"
  button-ghost:
    backgroundColor: "transparent"
    textColor: "{colors.papel-tenue}"
    rounded: "{rounded.ninguno}"
    padding: "8px 13px"
  chip:
    backgroundColor: "transparent"
    textColor: "{colors.papel-tenue}"
    typography: "{typography.body-secundario}"
    rounded: "{rounded.ninguno}"
    padding: "8px 18px"
  chip-active:
    backgroundColor: "{colors.papel}"
    textColor: "{colors.tinta}"
    rounded: "{rounded.ninguno}"
  nav-tab:
    backgroundColor: "transparent"
    textColor: "{colors.papel-tenue}"
    typography: "{typography.label}"
    rounded: "{rounded.ninguno}"
    padding: "7px 12px"
  nav-tab-active:
    textColor: "{colors.lila-sello}"
  input-search:
    backgroundColor: "#18191c"
    textColor: "{colors.papel}"
    rounded: "{rounded.ninguno}"
    padding: "7px 10px"
  fila-canal:
    backgroundColor: "transparent"
    textColor: "{colors.papel}"
    typography: "{typography.body}"
    rounded: "{rounded.ninguno}"
    height: "{spacing.fila}"
  fila-canal-focus:
    backgroundColor: "{colors.papel}"
    textColor: "{colors.tinta}"
  placa-canal:
    backgroundColor: "{colors.pliego}"
    textColor: "{colors.papel}"
    rounded: "{rounded.ninguno}"
  marcador-numero:
    backgroundColor: "{colors.lila-sello}"
    textColor: "{colors.tinta}"
    typography: "{typography.reloj}"
    padding: "2px 14px"
  sello-favorito:
    backgroundColor: "{colors.tinta}"
    rounded: "{rounded.circulo}"
    size: "36px"
---

# Design System: kumikiTV

## Overview

**Creative North Star: "El pliego de tinta"**

kumikiTV es una guía de canales impresa al revés: tinta casi negra en lugar de papel, letra color papel en lugar de tinta, filetes de un píxel y marcas de registro de imprenta. Se ve desde el sillón, a unos 3 m, en la TV de la sala y muchas veces de noche; por eso todo lo que se lee mide 22 px o más y la jerarquía sale del tamaño y de la inversión papel/tinta, no del peso ni del color. Una sola grotesca (Geist) habla por toda la app; su hermana mono (Geist Mono, cifras tabulares) lleva los números de canal y las horas para que las columnas no bailen.

El pliego no es plano: el fondo de tinta deriva a cálido en la esquina superior izquierda y a frío en la inferior derecha, como papel entintado a mano. Encima solo hay rectángulos: radio cero en botones, chips, placas, filas, campos y menús. La única curva del sistema es el círculo, reservado al sello KU·MI·KI, al avatar y a las perillas de control. Un solo acento, el lila del sello, marca foco, selección y "en vivo"; las tres huellas de los gatos (Haku, Kumi, Suki) solo viven dentro del sello.

El movimiento distintivo es la fila con foco: se invierte a papel con letra de tinta en 100 ms y cuatro cruces de registro lila se deslizan hasta enmarcarla en 120 ms. El resto del movimiento son respuestas cortas con salida exponencial y nunca pasa de 180 ms, salvo el giro único del sello al estampar un favorito (520 ms). Todo respeta `gtk-enable-animations`.

**Key Characteristics:**
- Tinta #141517 con deriva cálida/fría en las esquinas; letra papel, nunca blanco puro.
- Una grotesca para todo (Geist) y una mono tabular para números y horas (Geist Mono).
- Radio cero en toda superficie; el círculo solo para el sello y controles redondos.
- Un solo acento: lila del sello para foco, selección y "en vivo".
- Foco = inversión a papel + cuatro cruces de registro.
- Escala de 3 m: lectura ≥ 22 px, etiquetas ≥ 18 px a 840 px de alto, y todo crece con la ventana.

## Colors

Un pliego de tinta fría casi negra, letra de papel cálido y un único acento lila pálido; el color de verdad (pelirrojo, gris, crema) queda encerrado en el sello.

### Primary
- **Lila del sello** (lila-sello): foco de teclado (contorno de 2 px), pestaña activa con subrayado de 2 px, barras de avance del programa, "EN VIVO" en las placas OSD, marcador del número tecleado, cruces de registro y casillas marcadas. Es el único color de interacción.
- **Lila hondo** (lila-hondo): fondo de estados "encendidos" de baja intensidad (botón de icono activo, opción activa de una lista, avatar).

### Neutral
- **Tinta** (tinta): fondo de toda la app, de las placas OSD y letra sobre papel cuando una fila se invierte.
- **Tinta honda** (tinta-honda): fondo de la ficha de logo de canal, para que los logos oscuros se distingan del pliego.
- **Pliego** (pliego) y **Pliego alto** (pliego-alto): placas de "Mis canales", paneles, diálogos y teclas del panel de atajos; dos escalones tonales, sin sombra.
- **Filete** (filete): contornos de 1 px de chips, campos, placas, menús y la línea que abre la guía.
- **Filete suave** (filete-suave): separador de 1 px entre filas de la guía y borde inferior de la barra superior.
- **Papel** (papel): toda la letra principal, el botón primario, el chip activo y la fila con foco invertida.
- **Papel tenue** (papel-tenue): números de canal, horas, subtítulos ("Mis canales"), pestañas inactivas.
- **Papel apagado** (papel-apagado): categoría, "Después", "Sin guía de programación", marcadores de posición.
- **Deriva cálida / Deriva fría** (deriva-calida, deriva-fria): solo como degradados radiales al 55 % de opacidad desde las esquinas del pliego (`.app-root`); nunca como relleno de componente.
- **Negro video** (negro-video): detrás del video; las barras del reproductor van en #0c0d0f con filete #1f2023.

### Tertiary
- **Haku** (haku), **Kumi** (kumi, con la parte baja de la almohadilla en blanco papel) y **Suki** (suki): las tres huellas del sello, en ese orden. No se usan fuera del sello.

### Named Rules
**The Una Sola Tinta de Color Rule.** El lila del sello es el único acento de interacción. Si algo pide atención y no es foco, selección o "en vivo", se resuelve con tamaño o con inversión papel/tinta, no con otro color.

**The Papel No Es Blanco Rule.** La letra es papel (#efeeea). El blanco puro no aparece en la interfaz GTK ni en las placas OSD.

**The Gatos en el Sello Rule.** Pelirrojo, gris y crema existen solo como las tres huellas del sello KU·MI·KI.

## Typography

**Display Font:** Geist (con Noto Sans, sans-serif)
**Body Font:** Geist (con Noto Sans, sans-serif)
**Label/Mono Font:** Geist Mono (con monospace), cifras tabulares (`tnum`)

**Character:** Una grotesca neutra y abierta, en peso regular a gran tamaño, que se lee como la composición de una guía impresa; la mono solo aparece donde hay cifras alineadas en columna. Ambas fuentes van empaquetadas con la app (variables, licencia OFL) y se registran antes de crear la ventana; si fallan, interfaz.css cae a Noto Sans.

### Hierarchy
Tamaños de diseño a 840 px de alto de ventana. La app escala todas las letras de CSS por alto/840, limitado entre 1.0 y 1.6 en pasos de 0.05, así que en una TV de 1080p 22 px rinde ~28 px. Las medidas fijas de la guía (filas, logos, sello) siguen el mismo factor.

- **Display** (400, 46px, -0.02em): título de la sección ("TV en vivo"). Regular, nunca negrita.
- **Title** (400, 20px): encabezados de bloque en papel tenue ("Mis canales").
- **Headline** (500, 22px): nombre del canal en filas y placas.
- **Body** (400, 22px): programa de ahora; texto de estado vacío.
- **Body secundario** (400, 18px): categoría, "Después", conteo de canales, chips de categoría, programa dentro de las placas.
- **Label** (600, 18px): pestañas de la barra superior.
- **Número** (Geist Mono 500, 22px, tnum): número de canal, alineado a la derecha en su columna. Horas de fin a 18px.
- **Reloj** (Geist Mono 500, 26px, tnum): reloj de la sección; el marcador del número tecleado usa el mismo tamaño a 600 sobre lila.

En las placas OSD (medidas a 1080 px de alto): número 58 px mono, nombre 58 px negrita, "Ahora" 36 px, horas 28–30 px mono, ayuda 26 px.

### Named Rules
**The Jerarquía Sin Peso Rule.** En las superficies del pliego la jerarquía sale del tamaño, del tono de papel y de la inversión, no de la negrita. El display va en 400.

**The Cifras en Columna Rule.** Todo número de canal y toda hora va en Geist Mono con `tnum`.

**The Tres Metros Rule.** Lo que se lee mide ≥ 22 px y las etiquetas ≥ 18 px a 840 px de alto; nada de letra diminuta en superficies nuevas.

## Layout

La pantalla se lee de arriba abajo como un pliego: barra superior de tinta (54 px, padding 4px 18px) con el sello de 26 px y "kumikiTV", pestañas a 18 px y buscador a la derecha; debajo el título display con el conteo y el reloj alineado a la derecha; la tira horizontal de placas "Mis canales"; una fila de chips de categoría; y la guía, que abre con un filete de 1 px y apila filas de 88 px separadas por filetes suaves. Cada fila es una columna fija: número mono a la derecha, logo, nombre con categoría debajo, programa de ahora con barra de 3 px y hora de fin, y "Después" a la derecha.

El espaciado es corto y repetido: 4 px dentro de fichas de logo, 8 px entre chips, 18 px de padding lateral en chips y barra, 24 px en estados vacíos. Las cruces de registro sobresalen 21 px de la fila, así que el contenedor de la guía reserva un margen de 26 px para que nunca se recorten.

Sobre el video, las placas OSD se anclan abajo a la izquierda a 80 px del borde (medidas a 1080 px de alto y escaladas al OSD real), con un ancho máximo de 1120 px; el panel de canales muestra 7 filas de 96 px centrado en vertical.

**The Escala con la Ventana Rule.** Ninguna medida de la guía es absoluta: letra y medidas fijas se multiplican por el mismo factor (alto/840, 1.0–1.6).

## Elevation & Depth

El pliego es plano. La profundidad sale de dos escalones tonales (pliego, pliego alto) sobre la tinta, de filetes de 1 px y de la deriva cálida/fría del fondo, no de sombras. Las superficies nuevas del mundo (filas, placas, chips, placas OSD) no llevan sombra; la placa OSD es tinta al 95 % con filete de 1 px.

### Named Rules
**The Filete, No Sombra Rule.** Para separar, un filete de 1 px; para destacar, inversión a papel. Una sombra no separa nada en este mundo.

## Shapes

Rectángulos de radio cero en todo: botones, chips, campos, menús, paneles, filas, placas, fichas de logo, barras de avance y el contorno de foco (`-gtk-outline-radius: 0`). Las imágenes de proveedor (logos y pósters) se recortan en esquina recta. El círculo es la excepción deliberada: el sello KU·MI·KI, el avatar, las perillas de los deslizadores y los botones redondos del reproductor. El estado vacío de "Mis canales" usa un contorno discontinuo de 1 px, como un hueco por llenar en el pliego.

La forma firma del sistema es la cruz de registro: dos trazos de 2 px con brazo de 11 px y un círculo de registro de radio ~5 px, colocada 10 px por fuera de cada esquina del elemento con foco. En las placas OSD la cruz va sin círculo, rellena, con brazo de 14 px y salida de 12 px a escala 1080.

## Components

### Buttons
Rectángulos firmes, sin sombra ni degradado.
- **Shape:** esquinas rectas (0px).
- **Primary:** rectángulo lleno de papel con letra de tinta en 700, padding 9px 17px; al pasar el puntero aclara a #fbfaf7, al presionar baja a #d9d7d2.
- **Secondary:** pliego alto (#232427) con contorno de 1 px #3a3c3f, padding 8px 13px; al pasar, #2e3033 con contorno #55575b.
- **Ghost / Icono:** transparentes en papel tenue; al pasar, fondo #1e1f22 y letra papel. El botón de icono activo va en lila sobre lila hondo.
- **Hover / Focus:** transiciones de 140 ms con `cubic-bezier(0.16, 1, 0.3, 1)`; el foco de teclado es un contorno lila de 2 px a 2 px de distancia, recto.

### Chips
- **Style:** transparentes con contorno de 1 px filete, letra papel tenue; en TV en vivo a 18 px regular con padding 8px 18px.
- **State:** el activo se invierte a papel con letra de tinta; con foco, el contorno pasa a lila; activo y con foco a la vez lleva un filete interior de tinta de 2 px.

### Cards / Containers (placas)
- **Corner Style:** recto (0px).
- **Background:** pliego al 70 % sobre la deriva, contorno de 1 px filete.
- **Shadow Strategy:** ninguna (ver Elevation & Depth).
- **Contenido:** logo a la izquierda, número mono y nombre en una línea, programa de ahora a 18 px con barra y hora de fin.
- **Focus:** igual que la fila de la guía: inversión a papel en 100 ms.

### Inputs / Fields
- **Style:** fondo #18191c, contorno de 1 px filete, radio 0, padding 7px 10px (buscador) o 10px 12px (formularios); icono y marcador de posición en papel apagado.
- **Focus:** el contorno pasa a lila.
- **Disabled:** opacidad 0.5.

### Navigation
Pestañas de texto a 18 px/600 en papel tenue, sin fondo ni contorno, padding 7px 12px. Al pasar el puntero, fondo #1e1f22 y letra papel. La activa va en lila con un subrayado interior de 2 px lila. La marca a la izquierda: sello de 26 px y "kumikiTV" a 18 px/700.

### Fila de la guía (signature)
La fila de 88 px es la unidad del sistema. En reposo es transparente con filete suave inferior. Con foco se invierte: fondo papel, toda la letra en tinta (los textos secundarios bajan a #55575b), la ficha de logo pasa a tinta, la barra de avance a tinta sobre #c9c7c2. La inversión dura 100 ms con salida exponencial. Las cuatro cruces de registro lila la enmarcan y se deslizan a la siguiente fila con ↑/↓ en 120 ms (salida exponencial); sin animaciones del sistema, saltan sin deslizarse.

### Sello KU·MI·KI (signature)
Aro de filete con tres huellas de gato (Haku, Kumi con la almohadilla mitad blanca, Suki) dibujado con Cairo, nítido de 20 a 96 px. A 22 px de radio o más añade el texto "KU · MI · KI · KUMIKITV" en Geist Mono alrededor y un aro interior, con las huellas en fila; sin el aro de texto las huellas van en triángulo (Haku y Suki arriba, Kumi abajo) para salir el doble de grandes. La lámina de referencia está en PhotoCraft: `kumikitv-logo-huellas.pcraft`; los iconos de ventana salen del mismo dibujo (`arte/kumikitv-*.png`). Es la marca en la barra superior (26 px, aro papel), el sello de favorito sobre la esquina del logo (36 px, relleno de tinta para que se lea sobre papel o sobre logos) y la ilustración del estado vacío (64 px con texto). Al estampar un favorito gira una sola vez en 520 ms con salida exponencial; nunca gira en bucle.

### Placas OSD (signature)
Lo que se ve sobre el video lo dibuja mpv como eventos ASS con la misma paleta, la misma letra y las mismas cruces. La placa de canal: tinta al 95 % con filete, cruces lila por fuera de las esquinas, número mono en papel tenue, nombre en papel, "EN VIVO · hora" en lila mono, "Ahora" con barra lila de 4 px y "Después" en papel apagado; la ayuda de teclas va encima, en papel con borde de tinta. El panel de canales repite la fila de la guía: la fila con foco va en papel. El marcador del número tecleado es un bloque lila con la cifra en mono de tinta.

## Do's and Don'ts

### Do:
- **Do** invertir a papel (#efeeea) con letra de tinta (#141517) para marcar el foco de una fila o placa, en 100 ms.
- **Do** enmarcar el elemento con foco de la guía con cuatro cruces de registro lila: trazo de 2 px, brazo de 11 px, 10 px por fuera de la esquina, deslizamiento de 120 ms con salida exponencial.
- **Do** poner todo número de canal y toda hora en Geist Mono con cifras tabulares.
- **Do** medir lo legible a ≥ 22 px y las etiquetas a ≥ 18 px a 840 px de alto, y dejar que la escala de ventana (1.0–1.6) haga el resto.
- **Do** separar con filetes de 1 px (#34363a, #27282b) y escalones tonales, con radio 0 en toda superficie.
- **Do** dibujar las placas sobre el video con la misma paleta, Geist y las mismas cruces.
- **Do** respetar `gtk-enable-animations`: sin animaciones, las cruces saltan y el sello no gira.

### Don't:
- **Don't** usar blanco puro para la letra; es papel.
- **Don't** añadir un segundo color de acento ni usar los colores de los gatos fuera del sello.
- **Don't** hacer girar el sello en bucle ni animarlo fuera del momento de estampar.
- **Don't** redondear esquinas de botones, chips, placas, filas, campos o imágenes; el círculo es solo del sello y de los controles redondos.
- **Don't** usar sombras para separar o destacar superficies del pliego.
- **Don't** convertir la guía en un muro de pósters ni en la parrilla azul genérica de IPTV.
- **Don't** usar neón ni etiquetas diminutas.
- **Don't** usar negrita para el display; la voz del pliego es regular a gran tamaño.
