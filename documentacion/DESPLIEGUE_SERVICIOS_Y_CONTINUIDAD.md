# Servicios y continuidad

Esta extensión incorpora la aprobación y atención de SOL-02/SOL-03 y la recuperación asistida SOL-04. La alta disponibilidad de Azure requiere una configuración compatible y una prueba independiente; esta publicación no cambia el nivel del plan ni habilita servidores adicionales.

## Actualizar la base existente

Conservar un respaldo reciente antes de actualizar. En pgAdmin, abrir **FIBERPERU Azure → fiberperu_db → Query Tool** y ejecutar en orden `database/08_recuperacion_acceso.sql` y `database/09_solicitudes_servicio.sql`. Son migraciones aditivas. No ejecutar `01_schema.sql`, que está reservado para recrear una base de desarrollo.

Verificar que existan `recuperacion_acceso`, `solicitud_servicio`, `historial_servicio` y `usuario.version_credenciales`. A continuación publicar el JAR nuevo y el frontend compilado. Los permisos de `fiberperu_app` se conceden en las migraciones si ese rol existe.

## Publicar desde Cloud Shell

Subir el JAR y el ZIP de frontend preparados para esta versión. En Bash:

```bash
az webapp deploy -g rg-fiberperu-dev -n fiberperu-api-dev --src-path ~/fiberperu-backend-servicios-20261129.jar --type jar
unzip -q -o ~/fiberperu-frontend-servicios-20261129.zip -d ~/fiberperu-frontend-servicios-20261129
export SWA_CLI_DEPLOYMENT_TOKEN="$(az staticwebapp secrets list -g rg-fiberperu-dev -n fiberperu-frontend-dev --query properties.apiKey -o tsv)"
npx --yes @azure/static-web-apps-cli@2.1.0 deploy ~/fiberperu-frontend-servicios-20261129 --env production
unset SWA_CLI_DEPLOYMENT_TOKEN
```

La publicación manual utiliza los artefactos locales que incluyen esta extensión. No relanzar un CD con una revisión anterior que todavía no contenga las migraciones y el código nuevo.

## Comprobación funcional compacta

1. SOL-02: como Coordinador, solicitar un reporte de fechas con datos existentes. Como Administrador, aprobar con motivo. Volver al solicitante y descargar el CSV. Conservar el registro cerrado y el historial con registro, aprobación y entrega. Verificar también que no permita entregar un reporte pendiente de aprobación.
2. SOL-03: solicitar una nueva cuenta de prueba con correo no existente y perfil predefinido. El Administrador aprueba, registra esa cuenta desde **Personas y accesos** y usa **Verificar alta y cerrar** en el servicio. Comprobar el rechazo del cierre mientras la cuenta no exista.
3. SOL-04: sobre esa cuenta de prueba activa, usar **Recuperar acceso**, registrar referencia y sustento, confirmar identidad y elegir una contraseña nueva privada. La auditoría queda pendiente. En una ventana privada, comprobar que la contraseña anterior falla y la nueva permite ingresar. Actualizar la auditoría del administrador: debe mostrar **Ingreso verificado** y su fecha. No enviar contraseñas en capturas ni incluirlas en el informe.
4. Salud: consultar `/api/v1/public/salud`. Debe responder `UP` cuando la conexión a PostgreSQL esté disponible. Incluye un identificador de instancia para posteriores pruebas de redundancia; un único identificador no demuestra HA.
5. Blob Storage: ejecutar `documentacion/probar_recuperacion_blob.sh` en Cloud Shell. El script crea un nombre aleatorio nuevo dentro de `continuidad/`, elimina temporalmente ese archivo, lo recupera y compara SHA-256. No elimina objetos anteriores ni modifica el nivel de Azure. Conservar el JSON y la salida real para el informe.

La evidencia publicada y las pruebas controladas deben incorporarse al mismo informe final antes de marcar la ejecución en Azure como verificada. Las pruebas H2 se identifican como locales, con datos ficticios.

## Estado comprobado al 30 de noviembre de 2026

- SOL-02: solicitud aprobada, CSV entregado y atención cerrada con historial.
- SOL-03: rechazo del cierre mientras faltaba la cuenta; alta autorizada comprobada y atención cerrada.
- SOL-04: contraseña anterior rechazada, nueva contraseña aceptada e ingreso marcado como verificado en la auditoría.
- KPI-04: control persistido y consulta por periodo comprobados en Azure. Las órdenes sin clasificar impiden publicar el porcentaje.
- Backups: copias automáticas de PostgreSQL y retención de siete días comprobadas; recuperación de una copia de 20 tablas y 196 registros con huellas coincidentes.
- Blob Storage: eliminación temporal y recuperación de un archivo de ensayo de 88 bytes, con SHA-256 coincidente y retención de siete días.
- HA: laboratorio temporal independiente en North Central US, conmutación planeada y recuperación de consultas; 20 tablas sin diferencias antes y después. La retirada del grupo fue verificada. El servidor habitual conserva Standard_B1ms y HA deshabilitada.
- Recuperación funcional: base restaurada, JAR y frontend locales operativos; navegación, órdenes, historial y lectura de los 16 archivos existentes mediante el backend comprobados. Se detuvieron los procesos del ensayo. Este ejercicio presupone Blob Storage disponible y no representa reconstrucción regional de Azure.

Las capturas, registros, periodos y límites de estas comprobaciones se consolidaron en los capítulos VIII, XII y XIII del informe final. La evidencia restante de atención de incidentes en Jira, correspondiente al capítulo XI, está a cargo del compañero responsable de esa herramienta.
