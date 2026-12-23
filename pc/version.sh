#!/bin/bash
# Escribe version.json, el aviso de versión nueva que leen las apps instaladas en Windows.
#   ./version.sh kumikiTV-0.2.0-Windows.exe "Primera novedad" "Segunda novedad"
# Al subirlo a main, los clientes reciben el aviso: antes debe estar publicada la versión con ese mismo archivo.
set -euo pipefail
[ $# -ge 2 ] || { sed -n 2,4p "$0"; exit 1; }
cd_pc=$(dirname "$0")
python3 -I - "$cd_pc" "$@" <<'P'
import hashlib, json, os, re, sys
pc, exe, *novedades = sys.argv[1:]
comun = open(f'{pc}/comun.py', encoding='utf-8').read()
nombre = re.search(r'^VERSION = "(.+)"', comun, re.M).group(1)
codigo = int(re.search(r'^CODIGO = (\d+)', comun, re.M).group(1))
archivo = nombre.replace(' ', '-')
if os.path.basename(exe) != f'kumikiTV-{archivo}-Windows.exe':
    sys.exit(f'El instalador no es el de la versión {nombre} que dice comun.py')
with open(exe, 'rb') as f:
    contenido = f.read()
repo = 'https://github.com/jefth1/Kumiki_TV_APPS/releases'
with open(f'{pc}/version.json', 'w', encoding='utf-8') as f:
    json.dump({
        'codigo': codigo, 'nombre': nombre, 'novedades': novedades,
        'archivo': f'{repo}/download/pc-v{archivo}/{os.path.basename(exe)}',
        'pagina': f'{repo}/tag/pc-v{archivo}',
        'sha256': hashlib.sha256(contenido).hexdigest(), 'tamano': len(contenido),
    }, f, ensure_ascii=False, indent=2)
    f.write('\n')
print(open(f'{pc}/version.json', encoding='utf-8').read())
P
