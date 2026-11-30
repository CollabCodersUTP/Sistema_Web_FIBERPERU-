#!/usr/bin/env bash
# Ensayo controlado: crea, elimina temporalmente y recupera SOLO un archivo nuevo.
# No modifica las evidencias del aplicativo ni elimina contenedores.
set -euo pipefail

cuenta='stfiberperu2026p01'
grupo='rg-fiberperu-dev'
contenedor='evidencias'
temporal="$(mktemp -d -t fiberperu-drd-XXXXXXXX)"
identificador="$(python3 -c 'import uuid; print(uuid.uuid4().hex)')"
blob="continuidad/ensayo-${identificador}.txt"
archivo="$temporal/original.txt"
recuperado="$temporal/recuperado.txt"
args=(--account-name "$cuenta" --container-name "$contenedor" --auth-mode key --only-show-errors)

politica="$temporal/politica.json"
az storage account blob-service-properties show -g "$grupo" --account-name "$cuenta" --query '{retencion:deleteRetentionPolicy,versionado:isVersioningEnabled}' -o json > "$politica"
habilitado="$(python3 -c 'import json,sys; print(str(json.load(open(sys.argv[1]))["retencion"].get("enabled",False)).lower())' "$politica")"
if [[ "$habilitado" != 'true' ]]; then
  printf 'Prueba detenida: no está habilitada la eliminación temporal de blobs.\n' >&2
  exit 1
fi
python3 - "$politica" <<'PY'
import json,sys
p=json.load(open(sys.argv[1]))
if p.get('versionado') is True:
    sys.exit('Prueba detenida antes de crear archivos: el versionado está habilitado; se requiere adaptar el ensayo a recuperación de versiones.')
print('Política comprobada: eliminación temporal habilitada; retención de',p['retencion'].get('days'),'días.')
PY
printf 'FIBERPERU: archivo nuevo de ensayo de continuidad.\nID: %s\n' "$identificador" > "$archivo"
az storage blob upload "${args[@]}" --name "$blob" --file "$archivo" --overwrite false --content-type text/plain --metadata ensayo=continuidad -o none
etag="$(az storage blob show "${args[@]}" --name "$blob" --query properties.etag -o tsv)"
inicio_utc="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
inicio_ns="$(date +%s%N)"
az storage blob delete "${args[@]}" --name "$blob" --if-match "$etag" -o none
existe_borrado="$(az storage blob exists "${args[@]}" --name "$blob" --query exists -o tsv)"
if [[ "$existe_borrado" != 'false' ]]; then
  printf 'No se confirmó la eliminación temporal. No se acredita el ensayo.\n' >&2
  exit 1
fi
az storage blob undelete "${args[@]}" --name "$blob" -o none
az storage blob download "${args[@]}" --name "$blob" --file "$recuperado" --overwrite false -o none
existe_recuperado="$(az storage blob exists "${args[@]}" --name "$blob" --query exists -o tsv)"
if [[ "$existe_recuperado" != 'true' ]]; then
  printf 'No se confirmó el archivo recuperado. No se acredita el ensayo.\n' >&2
  exit 1
fi
fin_ns="$(date +%s%N)"
fin_utc="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
huella_original="$(sha256sum "$archivo" | cut -d ' ' -f 1)"
huella_recuperada="$(sha256sum "$recuperado" | cut -d ' ' -f 1)"
if [[ "$huella_original" != "$huella_recuperada" ]]; then
  printf 'El archivo recuperado no coincide. No se acredita integridad.\n' >&2
  exit 1
fi
python3 - "$blob" "$inicio_utc" "$fin_utc" "$inicio_ns" "$fin_ns" "$huella_original" "$huella_recuperada" "$politica" "$recuperado" <<'PY'
import json,sys
from pathlib import Path
blob,inicio,fin,ns1,ns2,h1,h2,politica,recuperado=sys.argv[1:]
config=json.load(open(politica))
resultado={
    'cuenta':'stfiberperu2026p01','contenedor':'evidencias','archivoEnsayo':blob,
    'eliminacionTemporalConfirmada':True,'recuperacion':'VERIFICADA',
    'existenciaPosteriorConfirmada':True,
    'retencionBorradoDias':config['retencion'].get('days'),
    'versionadoHabilitado':config.get('versionado') is True,
    'inicioUTC':inicio,'finUTC':fin,
    'duracionEnsayoSegundos':round((int(ns2)-int(ns1))/1_000_000_000,3),
    'sha256Original':h1,'sha256Recuperado':h2,'integridadCoincide':h1==h2,
    'tamanoRecuperadoBytes':Path(recuperado).stat().st_size,
    'alcance':'Archivo de ensayo creado para esta prueba; duración incluye eliminación, recuperación y descarga.'
}
destino=Path.home()/('fiberperu-resultado-blob-'+blob.rsplit('/',1)[-1].replace('.txt','.json'))
destino.write_text(json.dumps(resultado,indent=2,ensure_ascii=False),encoding='utf-8')
print(json.dumps(resultado,indent=2,ensure_ascii=False))
print('Resultado guardado:',destino)
PY
