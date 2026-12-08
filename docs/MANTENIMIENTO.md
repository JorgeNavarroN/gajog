# GAJOG TKD — Mantenimiento del proyecto

## Backups con scripts .bat (Windows)

### `backup-bd.bat` y `respaldo-bd.ps1`

`backup-bd.bat` ejecuta `respaldo-bd.ps1`. Ambos utilizan `DB_URL`,
`DB_USERNAME` y `DB_PASSWORD`, o los valores de
`src/main/resources/application-local.properties`.

El script genera `backups/manual_AAAAMMDD_HHMMSS.sql.zip` y registra el resultado
en `logs/mantenimiento.log`. El acceso `backup-bd.bat` conserva los archivos
durante un día. `respaldo-bd.ps1` utiliza 7 días si se ejecuta directamente.
En TiDB configura SSL y omite eventos y rutinas de MySQL. En MySQL incluye
eventos, rutinas y triggers. La tarea de `programar-backups.bat` conserva su
frecuencia de 5 minutos.

```powershell
.\scripts\windows\backup-bd.bat
```

### `backup-proyecto.bat` — todo el sistema

```bat
tar -a -c -f "backups\proyecto\gajog_AAAAMMDD_HHMMSS.zip" --exclude=build --exclude=.gradle ... -C "%PROYECTO%" .
```


### `programar-backups.bat` — cada 5 minutos

```bat
schtasks /create /f /tn "GAJOG\Backup-BD-MySQL" /sc minute /mo 5 /tr "...\backup-bd.bat"
schtasks /create /f /tn "GAJOG\Backup-Proyecto" /sc minute /mo 5 /tr "...\backup-proyecto.bat"
```

| Comando | Para qué |
|---|---|
| `programar-backups.bat` | Crea las dos tareas |
| `programar-backups.bat ver` | Muestra próxima ejecución y último resultado |
| `programar-backups.bat quitar` | Elimina las tareas |

Las tareas se ven en **Inicio → Programador de tareas → Biblioteca → GAJOG**.

## Cronjobs en Linux

`scripts/linux/crontab.txt` — se agrega con `sudo vi /etc/crontab`:

```
# Min Hora Día Mes DíaSem Usuario Script
30  21   *   *   *      root  /opt/gajog/scripts/linux/gajog-mantenimiento.bash            # 9:30 p.m. diario
0   6    *   *   1      root  /opt/gajog/scripts/linux/gajog-mantenimiento.bash completo   # lunes 6:00 a.m.
*/5 *    *   *   *      root  /opt/gajog/scripts/linux/backup.bash                         # BD cada 5 min
*/5 *    *   *   *      root  /opt/gajog/scripts/linux/backup-proyecto.bash                # proyecto cada 5 min
```

`gajog-mantenimiento.bash` además verifica la salud del
sistema, aplica retención, comprime logs los lunes y deja todo en `logs/mantenimiento.log`.
Instalación automática: `sudo bash scripts/linux/instalar-cron.sh`.

## Jobs en la base de datos (MySQL Event Scheduler)

| Evento | Horario | Procedimiento / acción |
|---|---|---|
| `ev_mensualidades_vencidas` | Diario 00:30 | `CALL sp_marcar_mensualidades_vencidas()` |
| `ev_limpieza_auditoria` | Semanal | `CALL sp_limpiar_auditoria_jobs()` |
| `ev_prueba_cada_minuto` | Cada minuto (demo) | `INSERT INTO auditoria_jobs ...` |

```sql
CREATE EVENT ev_mensualidades_vencidas
    ON SCHEDULE EVERY 1 DAY
    DO CALL sp_marcar_mensualidades_vencidas();
```

Comprobar: `SHOW EVENTS;` y `SELECT * FROM auditoria_jobs ORDER BY id DESC;`

## Jobs dentro de la aplicación (Spring `@Scheduled`)

| Tarea | Cron (Spring) | Qué hace |
|---|---|---|
| `respaldoDiario` | `0 0 2 * * *` | Respaldo de la BD desde Java (`backups/gajog_*.sql.gz`) |
| `verificarSalud` | `0 */5 * * * *` | Revisa BD, memoria y disco; deja `SALUD OK/ALERTA` en el log |
| `marcarMensualidadesVencidas` | `0 30 0 * * *` | Mensualidades PENDIENTE → VENCIDA |

Se ven en `/actuator/scheduledtasks` y en el panel `/monitoreo` (botón *Generar respaldo ahora*).

## Plan de mantenimiento

| Tipo | Actividad | Frecuencia | Herramienta | Responsable |
|---|---|---|---|---|
| Preventivo | Backup de la base de datos | Cada 5 min (demo) / diario 21:30 (producción) | `backup-bd.bat`, `backup.bash` | Joaquín Jáuregui |
| Preventivo | Backup del proyecto completo | Cada 5 min (demo) / diario (producción) | `backup-proyecto.bat` | Amir Santos |
| Preventivo | Verificar salud del sistema | Cada 5 y 15 min | `@Scheduled`, `verificar-salud.ps1` | Automático |
| Preventivo | Rotación y limpieza de logs y respaldos | Diario | Logback, retención en scripts | Automático |
| Preventivo | Revisar `errores.log` y `seguridad.log` | Semanal | Panel `/monitoreo` | Jorge Navarro |
| Correctivo | Corregir errores reportados | Según incidencia | GitHub (rama + Pull Request) | Responsable del módulo |
| Correctivo | Restaurar datos dañados | Según incidencia | `restaurar-bd.ps1` | Joaquín Jáuregui |
| Adaptativo | Actualizar dependencias (Spring Boot, MySQL Connector) | Mensual | Gradle / Maven + pruebas | Luis Castro |
| Perfectivo | Optimizar pantallas lentas (PageSpeed, peticiones LENTA del log) | Mensual | Lighthouse, `/monitoreo` | Responsable del módulo |
| Evolutivo | Nueva versión del sistema | Por entrega | `generar-war.ps1` → `desplegar-tomcat.ps1` | Jorge Navarro |

## Procedimientos

| Situación | Procedimiento |
|---|---|
| Recuperar la base de datos | Descomprimir el `.sql.gz` y ejecutarlo en Workbench, o `restaurar-bd.ps1 -Archivo ...` |
| Recuperar el sistema completo | Descomprimir el `.zip` de `backups\proyecto\` en una carpeta nueva y ejecutar `gradlew bootRun` |
| Nueva versión | `generar-war.ps1` → `desplegar-tomcat.ps1` (guarda el WAR anterior) |
| Volver a la versión anterior | Copiar el WAR de `webapps-respaldo` a `webapps\gajog.war` |
| Disco lleno | Los scripts ya conservan una cantidad fija de respaldos; revisar `backups\` |




## Generación automática de mensualidades y propiedades configurables

El componente `GeneracionMensualidadesScheduler` (propio del módulo de Mensualidades, sin modificar `TareasProgramadas`) ejecuta automáticamente la creación de cuotas del mes actual el día 1 de cada mes a las `00:10` (hora `America/Lima`).

- **Regla de negocio:** crea una cuota `PENDIENTE` por cada alumno en estado `ACTIVO` con al menos una matrícula `ACTIVA` que no posea cuota en ese período, tomando el monto de la tarifa vigente de `MENSUALIDAD` y fijando como vencimiento el último día del mes.
- **Idempotencia:** verifica existencia previa y respeta la restricción única `(alumno_id, anio, mes)`. Puede dispararse también de forma manual desde `/mensualidades` (botón *Generar cuotas del mes*, exclusivo para `ADMINISTRADOR`).
- **Migración en producción (`ddl-auto=none`):** antes de desplegar un nuevo WAR en producción, ejecutar el respaldo (`respaldo-bd.ps1`) y aplicar el script aditivo `scripts/sql/mejoras-mensualidades-asistencia.sql`.

| Propiedad | Valor por defecto | Uso |
|---|---|---|
| `gajog.mensualidades.generacion.cron` | `0 10 0 1 * *` | Expresión cron de generación mensual automática |
| `gajog.mensualidades.anular-solo-admin` | `false` | Si es `true`, restringe anular pagos y eliminar cuotas solo a `ADMINISTRADOR` |
| `gajog.mensualidades.tamano-pagina` | `25` | Registros por página en la tabla de mensualidades |
| `gajog.asistencia.dias-atras` | `30` | Ventana de días hacia atrás en el desplegable Fecha |
| `gajog.asistencia.dias-edicion` | `7` | Días permitidos al `INSTRUCTOR` para corregir o cancelar una clase (`ADMINISTRADOR` sin límite) |
| `gajog.asistencia.exigir-mensualidad-pagada` | `false` | Si es `true`, deshabilita en asistencia a alumnos sin mensualidad pagada del mes |
| `gajog.asistencia.restringir-instructor-sin-perfil` | `false` | Si es `true`, bloquea a usuarios `INSTRUCTOR` sin fila vinculada en `instructores` |
