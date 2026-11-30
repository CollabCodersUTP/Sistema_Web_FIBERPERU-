#!/usr/bin/env python3
"""Laboratorio autorizado. Solo crea/retira recursos del grupo de ensayo fijo."""
import argparse
import json
from datetime import datetime, timezone, timedelta
from pathlib import Path
import subprocess
import time

SOURCE_RG = 'rg-fiberperu-dev'
SOURCE_SERVER = 'fiberperu-pg-p01'
LAB_RG = 'rg-fiberperu-lab-ha-20261129'
LAB_SERVER = 'fiberperu-pg-ha-lab-20261129'
LAB_MARKER = 'FIBERPERU_HA_20261129'
MANIFEST = Path.home() / 'fiberperu-laboratorio-ha-20261129.json'
GP_SKUS = {'Standard_D2s_v5', 'Standard_D2as_v5'}

def utc():
    return datetime.now(timezone.utc).isoformat(timespec='seconds').replace('+00:00', 'Z')

def az(*args):
    result = subprocess.run(['az', *args, '--only-show-errors', '-o', 'json'],
                            capture_output=True, text=True, encoding='utf-8')
    if result.returncode:
        raise RuntimeError(result.stderr.strip() or result.stdout.strip() or 'Azure CLI no completo la operacion.')
    return json.loads(result.stdout) if result.stdout.strip() else None

def write_manifest(data):
    MANIFEST.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding='utf-8')
    MANIFEST.chmod(0o600)

def server(rg, name):
    return az('postgres', 'flexible-server', 'show', '-g', rg, '-n', name)

def guarded_group():
    if LAB_RG == SOURCE_RG or LAB_SERVER == SOURCE_SERVER:
        raise RuntimeError('El destino de laboratorio coincide con el origen. Operacion detenida.')
    group = az('group', 'show', '-n', LAB_RG)
    if (group.get('tags') or {}).get('ensayoId') != LAB_MARKER:
        raise RuntimeError('El grupo no tiene la marca esperada del laboratorio. No se modifica ni elimina.')
    return group

def inventory():
    group = guarded_group()
    resources = az('resource', 'list', '-g', LAB_RG)
    expected = (group['id'].rstrip('/') + '/providers/Microsoft.DBforPostgreSQL/flexibleServers/' + LAB_SERVER).lower()
    for resource in resources:
        if resource['id'].lower() != expected:
            raise RuntimeError('Hay un recurso ajeno al inventario del ensayo: ' + resource['id'] + '. Se detiene la operacion.')
    return group, resources

def summarize(s):
    return {'servidor': s['name'], 'grupo': LAB_RG, 'id': s['id'],
            'estado': s.get('state'), 'nivel': (s.get('sku') or {}).get('tier'),
            'tamano': (s.get('sku') or {}).get('name'),
            'zona': s.get('availabilityZone'),
            'host': s.get('fullyQualifiedDomainName'),
            'altaDisponibilidad': s.get('highAvailability')}

def prepare(general_purpose=False, sku='Standard_D2s_v5', zone=None):
    if general_purpose and sku not in GP_SKUS:
        raise RuntimeError('El SKU no pertenece a los tamanos minimos autorizados para el ensayo.')
    if zone is not None and zone != '2':
        raise RuntimeError('Solo esta preparado el ensayo adicional en la zona logica 2.')
    source = server(SOURCE_RG, SOURCE_SERVER)
    if source.get('state') != 'Ready':
        raise RuntimeError('El origen no esta Ready. No se crea el laboratorio.')
    backups = az('postgres', 'flexible-server', 'backup', 'list', '-g', SOURCE_RG, '-s', SOURCE_SERVER)
    if not backups:
        raise RuntimeError('No se encontraron respaldos. No se crea el laboratorio.')
    # Punto conocido, dentro de la retencion; permite registrar la antiguedad usada.
    point = datetime.now(timezone.utc) - timedelta(minutes=10)
    earliest = (source.get('backup') or {}).get('earliestRestoreDate')
    if earliest and point <= datetime.fromisoformat(earliest.replace('Z', '+00:00')):
        raise RuntimeError('El punto de ensayo esta fuera del intervalo de restauracion disponible.')
    point_text = point.isoformat(timespec='seconds').replace('+00:00', 'Z')
    exists = az('group', 'exists', '-n', LAB_RG)
    if exists:
        group, resources = inventory()
    else:
        print('Creando el grupo exclusivo del laboratorio...', flush=True)
        group = az('group', 'create', '-n', LAB_RG, '-l', source['location'], '--tags',
                   'ensayoId=' + LAB_MARKER, 'temporal=true', 'origen=' + SOURCE_SERVER,
                   'inicioUTC=' + utc(), 'puntoRestauracionUTC=' + point_text)
        resources = []
    tags = group.get('tags') or {}
    saved = json.loads(MANIFEST.read_text(encoding='utf-8')) if MANIFEST.exists() else {}
    data = {'ensayoId': LAB_MARKER, 'grupoLaboratorio': LAB_RG,
            'servidorLaboratorio': LAB_SERVER, 'servidorOriginal': SOURCE_SERVER,
            'grupoOriginal': SOURCE_RG, 'origenId': source['id'],
            'inicioLaboratorioUTC': tags.get('inicioUTC', utc()),
            'puntoRestauracionSolicitadoUTC': tags.get('puntoRestauracionUTC', point_text),
            'retiradaPendiente': True, 'respaldosObservados': backups}
    if general_purpose:
        data['computoSolicitado'] = {'nivel': 'GeneralPurpose', 'sku': sku}
    if zone:
        data['zonaSolicitada'] = zone
    # Conservar tiempos ya registrados si solo se reanuda la consulta.
    for key in ('inicioRestauracionUTC', 'finRestauracionUTC', 'duracionRestauracionSegundos'):
        if key in saved and saved.get('ensayoId') == LAB_MARKER:
            data[key] = saved[key]
    write_manifest(data)
    if not resources:
        print('Restaurando una copia en ' + LAB_SERVER + '. Puede tardar varios minutos; espera a que termine.', flush=True)
        print('El servidor original conserva su configuracion. El retiro del laboratorio sigue pendiente.', flush=True)
        data['inicioRestauracionUTC'] = utc()
        write_manifest(data)
        start = time.monotonic()
        restore_args = ['postgres', 'flexible-server', 'restore', '-g', LAB_RG, '-n', LAB_SERVER,
                        '--source-server', source['id'], '--restore-time', data['puntoRestauracionSolicitadoUTC']]
        if general_purpose:
            restore_args += ['--tier', 'GeneralPurpose', '--sku-name', sku]
        if zone:
            restore_args += ['--zone', zone]
        try:
            az(*restore_args)
        except RuntimeError as error:
            data['ultimoError'] = str(error)
            data['errorRestauracionUTC'] = utc()
            data['fase'] = 'Restauracion rechazada; retirada pendiente de comprobacion'
            write_manifest(data)
            cleanup_capacity_failure(error)
            raise
        data['duracionRestauracionSegundos'] = round(time.monotonic() - start, 3)
        data['finRestauracionUTC'] = utc()
    else:
        print('El recurso ya existe; se consulta sin volver a restaurarlo.', flush=True)
    target = server(LAB_RG, LAB_SERVER)
    original_after = server(SOURCE_RG, SOURCE_SERVER)
    data['laboratorio'] = summarize(target)
    data['origenDespues'] = {'estado': original_after.get('state'), 'sku': original_after.get('sku'),
                            'altaDisponibilidad': original_after.get('highAvailability')}
    data['fase'] = 'Copia creada; faltan integridad, HA y pruebas' if target.get('state') == 'Ready' else 'Restauracion aun no Ready'
    write_manifest(data)
    print(json.dumps({k: v for k, v in data.items() if k != 'respaldosObservados'}, ensure_ascii=False, indent=2))
    print('Manifiesto guardado:', MANIFEST)
    print('RETIRO PENDIENTE: al terminar las pruebas se retirara exclusivamente ' + LAB_RG)

def custom_restore_supported(require_zone=False):
    result = subprocess.run(['az', 'postgres', 'flexible-server', 'restore', '--help'],
                            capture_output=True, text=True, encoding='utf-8')
    return (result.returncode == 0 and '--tier' in result.stdout and '--sku-name' in result.stdout
            and (not require_zone or '--zone' in result.stdout))

def retry_general_purpose(sku='Standard_D2s_v5', require_clean=False, zone=None):
    if sku not in GP_SKUS:
        raise RuntimeError('El SKU no esta autorizado para este laboratorio.')
    # La ayuda se consulta antes de eliminar cualquier recurso fallido.
    if not custom_restore_supported(require_zone=zone is not None):
        raise RuntimeError('Esta version de Azure CLI no muestra --tier y --sku-name para restore. Conserva la salida; no se elimina ni reintenta ningun recurso.')
    if az('group', 'exists', '-n', LAB_RG):
        if require_clean:
            raise RuntimeError('El grupo anterior todavia existe. Antes del intento AMD debe completarse y verificarse su retirada. No se crea ningun recurso.')
        _, resources = inventory()
        if resources:
            target = server(LAB_RG, LAB_SERVER)
            state = target.get('state')
            if state == 'Ready':
                print('La copia ya esta Ready. No se elimina ni se vuelve a crear.')
                print(json.dumps(summarize(target), ensure_ascii=False, indent=2))
                print('RETIRO PENDIENTE:', LAB_RG)
                return
            if state != 'Failed':
                raise RuntimeError('El laboratorio tiene estado ' + str(state) + '. Se espera su estado definitivo antes de reintentar; no se elimina.')
            print('Retirando exclusivamente la copia fallida del laboratorio: ' + LAB_SERVER, flush=True)
            az('postgres', 'flexible-server', 'delete', '-g', LAB_RG, '-n', LAB_SERVER, '--yes')
            remaining = az('resource', 'list', '-g', LAB_RG)
            if remaining:
                raise RuntimeError('La eliminacion de la copia fallida aun no se completa. No se inicia otro restore.')
    print('Solicitando restauracion directa en GeneralPurpose / ' + sku + '.', flush=True)
    if zone:
        print('Zona logica solicitada: ' + zone + '.', flush=True)
        prepare(general_purpose=True, sku=sku, zone=zone)
    elif sku == 'Standard_D2s_v5':
        prepare(general_purpose=True)
    else:
        prepare(general_purpose=True, sku=sku)

def retry_amd():
    retry_general_purpose(sku='Standard_D2as_v5', require_clean=True)

def retry_zone2():
    locations = az('account', 'list-locations')
    chile = next((x for x in locations if x.get('name') == 'chilecentral'), {})
    zones = {str(x.get('logicalZone')) for x in chile.get('availabilityZoneMappings') or []}
    if '2' not in zones:
        raise RuntimeError('La suscripcion no muestra la zona logica 2 de Chile Central. No se crea el laboratorio.')
    retry_general_purpose(sku='Standard_D2as_v5', require_clean=True, zone='2')

def cleanup_capacity_failure(error):
    if 'RegionalAllocationFailed' not in str(error):
        return False
    print('Azure rechazo la asignacion. Retirando el intento fallido del laboratorio...', flush=True)
    try:
        remove()
        return True
    except (RuntimeError, OSError, ValueError) as cleanup_error:
        print('RETIRO PENDIENTE: no se pudo confirmar la eliminacion: ' + str(cleanup_error), flush=True)
        return False

def status():
    if not az('group', 'exists', '-n', LAB_RG):
        print(json.dumps({'grupoLaboratorio': LAB_RG, 'existe': False, 'retiradaPendiente': False}, indent=2))
        return
    group, resources = inventory()
    print(json.dumps({'grupoLaboratorio': LAB_RG, 'tags': group.get('tags'),
                      'recursos': resources, 'retiradaPendiente': True}, ensure_ascii=False, indent=2))

def planned_failover():
    inventory()
    target = server(LAB_RG, LAB_SERVER)
    if (target.get('location', '').lower().replace(' ', '') != 'northcentralus'
            or (target.get('sku') or {}).get('name') != 'Standard_D2ads_v5'):
        raise RuntimeError('El servidor no coincide con el laboratorio regional autorizado. No se conmuta.')
    if target.get('state') != 'Ready' or (target.get('highAvailability') or {}).get('state') != 'Healthy':
        raise RuntimeError('Se requiere servidor Ready y HA Healthy antes de conmutar.')
    data = json.loads(MANIFEST.read_text(encoding='utf-8')) if MANIFEST.exists() else {}
    if data.get('inicioConmutacionUTC'):
        raise RuntimeError('Ya hay un intento de conmutacion registrado. Consultar su resultado antes de repetir.')
    data.update({'ensayoId': LAB_MARKER, 'grupoLaboratorio': LAB_RG,
                 'servidorLaboratorio': LAB_SERVER, 'retiradaPendiente': True,
                 'antesConmutacion': summarize(target), 'inicioConmutacionUTC': utc(),
                 'fase': 'Conmutacion planeada solicitada; no repetir automaticamente'})
    write_manifest(data)
    print('Iniciando una conmutacion PLANEADA exclusivamente del laboratorio...', flush=True)
    print('Inicio UTC:', data['inicioConmutacionUTC'], flush=True)
    start = time.monotonic()
    try:
        az('postgres', 'flexible-server', 'restart', '-g', LAB_RG, '-n', LAB_SERVER,
           '--failover', 'Planned')
    except RuntimeError as error:
        data.update({'errorConmutacion': str(error), 'errorConmutacionUTC': utc(),
                     'fase': 'Respuesta de conmutacion con error; comprobar estado sin repetir'})
        write_manifest(data)
        raise
    data.update({'finOperacionConmutacionUTC': utc(),
                 'duracionOperacionControlSegundos': round(time.monotonic() - start, 3),
                 'operacionCLICompletada': True,
                 'fase': 'Operacion CLI completada; faltan comprobaciones posteriores y retirada'})
    write_manifest(data)
    # Guardar primero el resultado de la operacion; las consultas posteriores pueden fallar por autenticacion.
    data['despuesConmutacion'] = summarize(server(LAB_RG, LAB_SERVER))
    data['originalDespuesConmutacion'] = {'estado': server(SOURCE_RG, SOURCE_SERVER).get('state')}
    data['notaMedicion'] = 'Duracion de la operacion de control de Azure; no equivale al tiempo de indisponibilidad del cliente.'
    write_manifest(data)
    print(json.dumps({k: data[k] for k in ('inicioConmutacionUTC', 'finOperacionConmutacionUTC',
          'duracionOperacionControlSegundos', 'despuesConmutacion', 'originalDespuesConmutacion',
          'retiradaPendiente', 'notaMedicion')}, ensure_ascii=False, indent=2))
    print('Resultado guardado:', MANIFEST)

def remove():
    if not az('group', 'exists', '-n', LAB_RG):
        print('El grupo del laboratorio ya no existe.')
        return
    group, resources = inventory()
    # El inventario solo admite el ID exacto del servidor nuevo, nunca el original.
    print('Retirando exclusivamente el grupo del laboratorio:', LAB_RG, flush=True)
    az('group', 'delete', '-n', LAB_RG, '--yes')
    if az('group', 'exists', '-n', LAB_RG):
        raise RuntimeError('Todavia existe el grupo. La retirada no se marca como completada.')
    data = json.loads(MANIFEST.read_text(encoding='utf-8')) if MANIFEST.exists() else {}
    data.update({'ensayoId': LAB_MARKER, 'grupoLaboratorio': LAB_RG,
                 'retiradaPendiente': False, 'eliminacionVerificadaUTC': utc()})
    write_manifest(data)
    print('RETIRADA VERIFICADA: el grupo del laboratorio ya no existe.')
    print('Manifiesto conservado:', MANIFEST)

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('accion', choices=['preparar', 'reintentar_gp', 'reintentar_amd', 'reintentar_zona2', 'estado', 'conmutar', 'retirar'])
    args = p.parse_args()
    try:
        {'preparar': prepare, 'reintentar_gp': retry_general_purpose, 'reintentar_amd': retry_amd,
         'reintentar_zona2': retry_zone2,
         'estado': status, 'conmutar': planned_failover, 'retirar': remove}[args.accion]()
    except (RuntimeError, OSError, ValueError) as error:
        print('OPERACION DETENIDA:', str(error), flush=True)
        print('Conserva esta salida y el resultado de la retirada. Comprueba el estado final del grupo antes de otro intento.')
        raise SystemExit(1)

if __name__ == '__main__':
    main()
