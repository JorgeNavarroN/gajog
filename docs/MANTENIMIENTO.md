# GAJOG TKD — Mantenimiento del proyecto

Basado en el material del curso (Sesión 33 *Mantenimiento I*: cronjobs, backups y
scripts; Sesión 34 *Mantenimiento II*: plan de mantenimiento).

## 1. Lo que pidió el docente y dónde está

| Pedido | Implementación | Archivo |
|---|---|---|
| Script **.bat** que haga **backup de la base de datos MySQL** | mysqldump con `--opt --events --routines --triggers --default-character-set=utf8`, comprimido `.sql.gz` | `scripts/windows/backup-bd.bat` |
| **Backup de todo el proyecto (sistema)** | Comprime la carpeta del sistema en `.zip` (sin carpetas regenerables) | `scripts/windows/backup-proyecto.bat` |
| Que el backup se haga **cada 5 minutos** | Programador de tareas de Windows (`schtasks /sc minute /mo 5`) — equivalente a `*/5 * * * *` de crontab | `scripts/windows/programar-backups.bat` |
| Job en `/etc/crontab` con un script bash (ejemplo `sumwav.bash` / `backup.bash`) | `backup.bash`, `backup-proyecto.bash`, `gajog-mantenimiento.bash` + líneas de crontab | `scripts/linux/` |
| Jobs en base de datos que ejecuten **procedimientos almacenados** | MySQL Event Scheduler: 3 eventos y 2 procedimientos | `scripts/sql/jobs-mysql.sql` |
| Plan de mantenimiento | Sección 7 de este documento | — |

## 2. Conceptos (repaso de clase)

| Concepto | Definición | En GAJOG |
|---|---|---|
| **Job** | Tarea que se ejecuta sola en un horario, sin intervención humana | Backups, mensualidades vencidas, verificación de salud |
| **Cronjob / crontab** | Programador de tareas de Linux; cada línea tiene minuto, hora, día, mes, día de la semana, usuario y comando | `scripts/linux/crontab.txt` |
| **Script** | Archivo de texto con instrucciones del sistema operativo | `.bat` (Windows), `.bash` (Linux), `.ps1` (PowerShell) |
| **Bash** | Intérprete de comandos de Linux en el que se escriben los scripts `.bash` | `backup.bash` |
| **Backup** | Copia de seguridad para recuperar datos o el sistema ante fallos | Base de datos + proyecto completo |
| **Event Scheduler** | Programador de jobs dentro de MySQL (`CREATE EVENT`) | `jobs-mysql.sql` |

## 3. Backups con scripts .bat (Windows)

### 3.1 `backup-bd.bat` — base de datos MySQL

```bat
"%MYSQLDUMP%" --opt --events --routines --triggers --default-character-set=utf8 ^
    --host=%DB_HOST% --port=%DB_PORT% -u %DB_USER% %DB_NAME% > "%ARCHIVO%"
```

1. Busca `mysqldump.exe` (PATH, XAMPP o MySQL Server).
2. Genera `backups\bd\bd_taekwondo_db_AAAAMMDD_HHMMSS.sql` y lo comprime a `.sql.gz`.
3. La contraseña viaja en la variable `MYSQL_PWD` (no queda visible en la línea de comandos).
4. Conserva los últimos 288 respaldos (un día completo si corre cada 5 minutos).
5. Escribe el resultado en `logs\backup.log` (`BACKUP_BD_OK` o `BACKUP_BD_FALLIDO`).

### 3.2 `backup-proyecto.bat` — todo el sistema

```bat
tar -a -c -f "backups\proyecto\gajog_AAAAMMDD_HHMMSS.zip" --exclude=build --exclude=.gradle ... -C "%PROYECTO%" .
```

Incluye código fuente, plantillas, configuración, scripts, documentación e historial
Git. Excluye lo que se regenera (`build`, `.gradle`, `bin`, `logs`, `backups`, `data`)
y el archivo con contraseñas (`application-local.properties`). Conserva los últimos 24.

### 3.3 `programar-backups.bat` — cada 5 minutos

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

## 4. Cronjobs en Linux (como en clase)

`scripts/linux/crontab.txt` — se agrega con `sudo vi /etc/crontab`:

```
# Min Hora Día Mes DíaSem Usuario Script
30  21   *   *   *      root  /opt/gajog/scripts/linux/gajog-mantenimiento.bash            # 9:30 p.m. diario
0   6    *   *   1      root  /opt/gajog/scripts/linux/gajog-mantenimiento.bash completo   # lunes 6:00 a.m.
*/5 *    *   *   *      root  /opt/gajog/scripts/linux/backup.bash                         # BD cada 5 min
*/5 *    *   *   *      root  /opt/gajog/scripts/linux/backup-proyecto.bash                # proyecto cada 5 min
```

`backup.bash` es el mismo script de la diapositiva *Programar Jobs diarios*:

```bash
mysqldump --opt --events --routines --triggers --default-character-set=utf8 \
  -u "$USUARIO" --password="$CLAVE" "$BASE" | gzip -c > bd_${BASE}_`date +%Y%m%d_%H%M%S`.sql.gz
```

`gajog-mantenimiento.bash` (equivalente a `sumwav.bash`) además verifica la salud del
sistema, aplica retención, comprime logs los lunes y deja todo en `logs/mantenimiento.log`.
Instalación automática: `sudo bash scripts/linux/instalar-cron.sh`.

## 5. Jobs en la base de datos (MySQL Event Scheduler)

`scripts/sql/jobs-mysql.sql` sigue la recomendación de clase: *los jobs ejecutan
procedimientos almacenados*.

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

## 6. Jobs dentro de la aplicación (Spring `@Scheduled`)

| Tarea | Cron (Spring) | Qué hace |
|---|---|---|
| `respaldoDiario` | `0 0 2 * * *` | Respaldo de la BD desde Java (`backups/gajog_*.sql.gz`) |
| `verificarSalud` | `0 */5 * * * *` | Revisa BD, memoria y disco; deja `SALUD OK/ALERTA` en el log |
| `marcarMensualidadesVencidas` | `0 30 0 * * *` | Mensualidades PENDIENTE → VENCIDA |

Se ven en `/actuator/scheduledtasks` y en el panel `/monitoreo` (botón *Generar respaldo ahora*).

## 7. Plan de mantenimiento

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

## 8. Demostración en clase (para el integrante que expone)

1. **Backup de la BD:** doble clic en `scripts\windows\backup-bd.bat`. Mostrar el archivo en `backups\bd\` y la línea `BACKUP_BD_OK` en `logs\backup.log`.
2. **Backup del proyecto:** doble clic en `scripts\windows\backup-proyecto.bat`. Mostrar el `.zip` en `backups\proyecto\`.
3. **Cada 5 minutos:** ejecutar `scripts\windows\programar-backups.bat`, abrir el **Programador de tareas** → carpeta **GAJOG** y mostrar las 2 tareas con su próxima ejecución. Esperar 5 minutos y mostrar los nuevos archivos.
4. **Job en MySQL:** ejecutar `scripts/sql/jobs-mysql.sql` en phpMyAdmin o Workbench; `SHOW EVENTS;` y luego `SELECT * FROM auditoria_jobs;` para ver una fila nueva por minuto.
5. **Crontab:** abrir `scripts/linux/crontab.txt` y explicar los campos `*/5 * * * * root script`.

## 9. Procedimientos

| Situación | Procedimiento |
|---|---|
| Recuperar la base de datos | Descomprimir el `.sql.gz` y ejecutarlo en Workbench, o `restaurar-bd.ps1 -Archivo ...` |
| Recuperar el sistema completo | Descomprimir el `.zip` de `backups\proyecto\` en una carpeta nueva y ejecutar `gradlew bootRun` |
| Nueva versión | `generar-war.ps1` → `desplegar-tomcat.ps1` (guarda el WAR anterior) |
| Volver a la versión anterior | Copiar el WAR de `webapps-respaldo` a `webapps\gajog.war` |
| Disco lleno | Los scripts ya conservan una cantidad fija de respaldos; revisar `backups\` |




## 10. Generación automática de mensualidades y propiedades configurables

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