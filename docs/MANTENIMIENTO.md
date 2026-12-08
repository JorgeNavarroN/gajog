# Mantenimiento en Windows

El mantenimiento utiliza dos archivos en `scripts`.

| Archivo | Función |
|---|---|
| `BACKUP BD.ps1` | Respalda la base MySQL o TiDB, restaura archivos SQL/ZIP/GZip y permite programar el respaldo |
| `BACKUP PROYECTO.ps1` | Comprime el proyecto y permite programar el respaldo |

## Ejecutar un respaldo

Desde la raíz del proyecto, en PowerShell:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File ".\scripts\BACKUP BD.ps1"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File ".\scripts\BACKUP PROYECTO.ps1"
```

La base utiliza `DB_URL`, `DB_USERNAME` y `DB_PASSWORD`. También puede leer
`.vscode/gajog-tidb-local.properties` o `src/main/resources/application-local.properties`.
`-Configuracion` permite indicar otro archivo de conexión y `-Mysqldump` la ruta
de `mysqldump.exe` cuando no está en PATH ni en las carpetas habituales de MySQL.

Los respaldos de la base se guardan en `backups/manual_*.sql.zip` y se conservan
un día por defecto, configurable con `-DiasRetencion`. El proyecto se guarda en
`backups/proyecto/gajog_*.zip`, conservando los últimos 24 archivos. El ZIP del
proyecto excluye credenciales locales, repositorio Git y carpetas generadas.
Los dos scripts registran sus resultados en `logs/mantenimiento.log`.

## Programar cada cinco minutos

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File ".\scripts\BACKUP BD.ps1" -Programar
powershell.exe -NoProfile -ExecutionPolicy Bypass -File ".\scripts\BACKUP PROYECTO.ps1" -Programar
```

Las tareas se llaman `GAJOG BACKUP BD` y `GAJOG BACKUP PROYECTO`. Ejecutan los
mismos archivos y evitan ejecuciones superpuestas de una tarea. Su estado se
consulta en el Programador de tareas de Windows.

## Restaurar la base

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File ".\scripts\BACKUP BD.ps1" -Restaurar ".\backups\manual_FECHA.sql.zip"
```

La restauración solicita escribir `SI` antes de reemplazar datos. Acepta SQL,
ZIP con un solo SQL y GZip. La operación conserva la codificación UTF-8.

## Tareas de la aplicación

Spring mantiene el respaldo diario, la verificación de salud y la actualización
de mensualidades vencidas mediante `@Scheduled`. El panel `/monitoreo` muestra
la salud y los registros del sistema para el administrador.

## Generación automática de mensualidades y propiedades configurables

El componente `GeneracionMensualidadesScheduler` (propio del módulo de Mensualidades, sin modificar `TareasProgramadas`) ejecuta automáticamente la creación de cuotas del mes actual el día 1 de cada mes a las `00:10` (hora `America/Lima`).

- **Regla de negocio:** crea una cuota `PENDIENTE` por cada alumno en estado `ACTIVO` con al menos una matrícula `ACTIVA` que no posea cuota en ese período, tomando el monto de la tarifa vigente de `MENSUALIDAD` y fijando como vencimiento el último día del mes.
- **Idempotencia:** verifica existencia previa y respeta la restricción única `(alumno_id, anio, mes)`. Puede dispararse también de forma manual desde `/mensualidades` (botón *Generar cuotas del mes*, exclusivo para `ADMINISTRADOR`).
- **Migración en producción (`ddl-auto=none`):** antes de desplegar un nuevo WAR en producción, ejecutar el respaldo (`scripts/BACKUP BD.ps1`) y aplicar el script aditivo `database/migrations/mejoras-mensualidades-asistencia.sql`.

| Propiedad | Valor por defecto | Uso |
|---|---|---|
| `gajog.mensualidades.generacion.cron` | `0 10 0 1 * *` | Expresión cron de generación mensual automática |
| `gajog.mensualidades.anular-solo-admin` | `false` | Si es `true`, restringe anular pagos y eliminar cuotas solo a `ADMINISTRADOR` |
| `gajog.mensualidades.tamano-pagina` | `25` | Registros por página en la tabla de mensualidades |
| `gajog.asistencia.dias-atras` | `30` | Ventana de días hacia atrás en el desplegable Fecha |
| `gajog.asistencia.dias-edicion` | `7` | Días permitidos al `INSTRUCTOR` para corregir o cancelar una clase (`ADMINISTRADOR` sin límite) |
| `gajog.asistencia.exigir-mensualidad-pagada` | `false` | Si es `true`, deshabilita en asistencia a alumnos sin mensualidad pagada del mes |
| `gajog.asistencia.restringir-instructor-sin-perfil` | `false` | Si es `true`, bloquea a usuarios `INSTRUCTOR` sin fila vinculada en `instructores` |
