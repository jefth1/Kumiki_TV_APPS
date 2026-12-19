#!/bin/bash
# Escribe version.json, el aviso de versión nueva que leen las apps instaladas.
#   ./version.sh kumikiTV-1.1.0.apk "Primera novedad" "Segunda novedad"
# Al subirlo a main, los clientes reciben el aviso: antes debe estar publicada la versión con ese mismo archivo.
set -euo pipefail
[ $# -ge 2 ] || { sed -n 2,4p "$0"; exit 1; }
apk=$1; shift
aapt=$(ls -d "${ANDROID_HOME:-$HOME/Android/Sdk}"/build-tools/*/aapt2 | sort -V | tail -1)
datos=$("$aapt" dump badging "$apk")
python3 -I - "$apk" "$datos" "$(dirname "$0")/version.json" "$@" <<'P'
import hashlib, json, os, re, sys
apk, datos, salida, *novedades = sys.argv[1:]
paquete, codigo, nombre = re.search(r"package: name='(.*?)' versionCode='(\d+)' versionName='(.*?)'", datos).groups()
if paquete != 'tv.kumikitv.app':
    sys.exit(f'No es la versión oficial: {paquete}')
with open(apk, 'rb') as f:
    contenido = f.read()
with open(salida, 'w') as f:
    json.dump({
        'codigo': int(codigo), 'nombre': nombre,
        'android': int(re.search(r"(?:minSdkVersion|sdkVersion):'(\d+)'", datos).group(1)),
        'novedades': novedades,
        'archivo': f'https://github.com/jefth1/Kumiki_TV_APPS/releases/download/movil-v{nombre}/kumikiTV-{nombre}.apk',
        'sha256': hashlib.sha256(contenido).hexdigest(), 'tamano': len(contenido),
    }, f, ensure_ascii=False, indent=2)
    f.write('\n')
print(open(salida).read())
P
