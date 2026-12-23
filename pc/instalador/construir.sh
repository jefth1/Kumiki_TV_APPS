#!/usr/bin/env bash
# Arma pc/dist/kumikiTV (la app completa para Windows). Se ejecuta en MSYS2 UCRT64.
set -euo pipefail
cd "$(dirname "$0")"

MPV_VERSION=v0.42.0
MPV_ZIP=mpv-$MPV_VERSION-x86_64-pc-windows-msvc.zip
MPV_SHA256=8dd69cbab079086765fa5d873c09513b2834b85d146c1301718a757e8c0595ef

SALIDA=../dist/kumikiTV
DENTRO=$SALIDA/_internal

pyinstaller --noconfirm --clean --distpath ../dist --workpath ../build kumikitv.spec

# mpv oficial, comprobado contra el hash publicado.
mkdir -p ../build
curl -fsSL -o "../build/$MPV_ZIP" \
  "https://github.com/mpv-player/mpv/releases/download/$MPV_VERSION/$MPV_ZIP"
echo "$MPV_SHA256  ../build/$MPV_ZIP" | sha256sum -c -
mkdir -p "$DENTRO/mpv"
unzip -oq "../build/$MPV_ZIP" mpv.exe vulkan-1.dll -d "$DENTRO/mpv"

# Licencias: las propias y las de cada paquete de MSYS2 cuyas DLL van dentro.
LICENCIAS=$SALIDA/licencias
mkdir -p "$LICENCIAS"
cp licencias/* "$LICENCIAS/"
cp ../fuentes/OFL-Geist.txt "$LICENCIAS/"
paquetes=$({
  find "$DENTRO" -iname '*.dll' -printf '%f\n' | while read -r dll; do
    [ -e "$MINGW_PREFIX/bin/$dll" ] && pacman -Qqo "$MINGW_PREFIX/bin/$dll" || true
  done
  for p in python python-gobject python-cairo python-requests python-certifi \
           python-urllib3 python-idna python-charset-normalizer adwaita-icon-theme; do
    pacman -Qq "$MINGW_PACKAGE_PREFIX-$p" 2>/dev/null || true
  done
} | sort -u)
{
  echo "Paquetes de MSYS2 incluidos (código fuente: https://packages.msys2.org)"
  echo
  # shellcheck disable=SC2086
  pacman -Q $paquetes
} > "$LICENCIAS/COMPONENTES.txt"
for p in $paquetes; do
  origen=$MINGW_PREFIX/share/licenses/${p#"$MINGW_PACKAGE_PREFIX"-}
  [ -d "$origen" ] && cp -r "$origen" "$LICENCIAS/" || true
done

cat "$LICENCIAS/COMPONENTES.txt"
ls "$LICENCIAS"
du -sh "$SALIDA"
