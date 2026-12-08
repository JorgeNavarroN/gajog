# GAJOG TKD — Plan de monitoreo

## 1. Objetivo

Saber en todo momento si el sistema está **disponible**, si **responde rápido**
y si alguien está **intentando atacarlo**, y dejar evidencia para diagnosticar
cualquier falla.

## 2. Logs estructurados con niveles (Logback + SLF4J)

Configuración: `src/main/resources/logback-spring.xml`.

| Archivo | Contenido | Rotación / retención |
|---|---|---|
| `logs/gajog.log` | Todo el sistema (INFO, WARN, ERROR) | Diario o 10 MB, 30 días, máx. 300 MB |
| `logs/seguridad.log` | Logins, bloqueos, cierres de sesión y accesos denegados (logger `SEGURIDAD`) | Diario, 90 días |
| `logs/errores.log` | Solo nivel ERROR con la traza | Diario, 60 días |
| `logs/gajog.json` | Mismo contenido en JSON formato **ECS** (Elastic Common Schema) | 10 MB, 15 días |
| `logs/mantenimiento.log` | Resultado de los scripts (respaldo, build, salud externa) | — |

Formato de cada línea (estructura fija, separada por `|`):

```
fecha y hora            | nivel | idPeticion | usuario | logger     | mensaje
2026-11-30 19:02:11.425 | INFO  | a1b2c3d4   | admin   | PETICIONES | GET /torneos -> 200 (38 ms)
```

El **idPeticion** (MDC) permite seguir todas las líneas de una misma petición.

### Uso de los niveles

| Nivel | Cuándo se usa | Ejemplos reales del sistema |
|---|---|---|
| ERROR | Falla que requiere atención | `RESPALDO_FALLIDO`, `SALUD ALERTA base de datos sin respuesta`, petición 5xx, `ALERTA cuenta bloqueada` |
| WARN | Situación anormal pero controlada | `LOGIN_FALLIDO`, `ACCESO_DENEGADO`, `LENTA GET ... (1520 ms)`, respuestas 4xx |
| INFO | Funcionamiento normal | `LOGIN_OK`, `RESPALDO_OK`, `SALUD OK`, `TAREA mensualidadesVencidas` |
| DEBUG | Detalle para depurar | Desactivado en producción |

Loggers del sistema: `SEGURIDAD`, `PETICIONES`, `MANTENIMIENTO`, `EXAMENES`, `com.utp.gajog`.

## 3. Herramienta de monitoreo: Spring Boot Actuator + Micrometer

| Endpoint | Acceso | Qué muestra |
|---|---|---|
| `/actuator/health` | Público (sin detalles) | `UP` / `DOWN`; con sesión de administrador: BD, disco, ping |
| `/actuator/info` | Público | Nombre y versión del sistema |
| `/actuator/metrics` | Administrador | Lista de métricas |
| `/actuator/metrics/{nombre}` | Administrador | Valor de una métrica |
| `/actuator/prometheus` | Administrador | Todas las métricas en formato Prometheus (para Grafana) |
| `/actuator/scheduledtasks` | Administrador | Tareas programadas y su cron |
| `/actuator/loggers` | Administrador | Ver o cambiar el nivel de log sin reiniciar |
| `/monitoreo` | Administrador | **Panel visual** con semáforo, métricas, respaldos y últimas líneas de log |

## 4. Métricas clave

| Métrica | Fuente | Umbral de alerta | Por qué importa en GAJOG |
|---|---|---|---|
| Base de datos activa (`gajog.bd.activa`) y latencia | Propia | 0 = CRÍTICO | Sin BD no hay matrículas, pagos ni torneos |
| Tiempo de respuesta promedio y máximo (`http.server.requests`) | Micrometer | Promedio ≥ 1 s | Experiencia del usuario en recepción y en el tatami |
| Peticiones lentas (`gajog.peticiones.lentas`) | Propia | > 1 s cada una | Detecta pantallas que hay que optimizar |
| Errores 5xx (`gajog.peticiones.errores`) | Propia | > 0 | Fallas del sistema |
| Memoria heap (`jvm.memory.used`) | Micrometer | ≥ 90 % | Evita caídas por falta de memoria |
| CPU del proceso (`process.cpu.usage`) | Micrometer | — | Carga del servidor |
| Disco libre | Propia | ≤ 10 % | Logs y respaldos necesitan espacio |
| Conexiones a BD (`hikaricp.connections.active`) | Micrometer | Todas ocupadas | Saturación del pool |
| Logins correctos / fallidos (`gajog.login`) | Propia | Muchos fallidos seguidos | Ataque de fuerza bruta (A07) |
| Accesos denegados (`gajog.acceso.denegado`) | Propia | Aumento brusco | Intentos de saltarse permisos (A01) |
| Respaldos (`gajog.respaldos`) | Propia | `fallido` > 0 | Garantiza poder recuperar datos |

## 5. Revisión automática

| Qué | Frecuencia | Dónde queda |
|---|---|---|
| `TareasProgramadas.verificarSalud()` dentro de la app | Cada 5 min | `gajog.log` (`SALUD OK` / `ADVERTENCIA` / `ALERTA`) |
| `despliegue/windows/verificar-salud.ps1` para una comprobación externa manual | A demanda | `logs/mantenimiento.log` |

El script externo detecta incluso cuando la aplicación está totalmente caída
(la revisión interna no podría avisarlo).

## 6. Procedimiento ante alertas

| Alerta | Acción |
|---|---|
| BD sin respuesta | Revisar TiDB Cloud (cluster activo), credenciales y conexión a internet; revisar `errores.log` |
| Memoria ≥ 90 % | Revisar peticiones lentas; aumentar `-Xmx` en `setenv.bat`; reiniciar Tomcat |
| Muchos `LOGIN_FALLIDO` del mismo usuario | La cuenta se bloquea sola 15 min; revisar la IP en `seguridad.log` |
| `RESPALDO_FALLIDO` | Ejecutar `scripts/BACKUP BD.ps1` a mano y revisar el mensaje |
| Peticiones lentas repetidas | Identificar la ruta en `gajog.log` y optimizar la consulta |

## 7. Ampliación opcional: Prometheus + Grafana

`/actuator/prometheus` ya entrega las métricas en el formato estándar. Para
gráficos históricos se configura Prometheus con:

```yaml
scrape_configs:
  - job_name: gajog
    metrics_path: /gajog/actuator/prometheus
    basic_auth: { username: admin, password: '...' }
    static_configs:
      - targets: ['localhost:8080']
```

y en Grafana se importa el tablero "JVM (Micrometer)".


## 8. Auditoría de los módulos Mensualidades y Asistencia

Además de los loggers existentes, los módulos de **Mensualidades** y **Asistencia**
registran auditoría estructurada después de confirmar cada transacción (`afterCommit`),
siguiendo el mismo patrón de `AuditoriaExamenes` y escribiendo en `logs/gajog.log`,
`logs/gajog.json` y `logs/errores.log`.

| Logger | Clase | Eventos registrados | Niveles |
|---|---|---|---|
| `MENSUALIDADES` | `AuditoriaMensualidades` | `PAGO_REGISTRADO`, `PAGO_EDITADO`, `MENSUALIDADES_GENERADAS`, `PAGO_ANULADO`, `MENSUALIDAD_ELIMINADA`, `OPERACION_RECHAZADA`, `ERROR_OPERACION` | `INFO` para cobros, ediciones y generación; `WARN` para anulaciones, eliminaciones e intentos rechazados; `ERROR` solo ante fallos inesperados |
| `ASISTENCIA` | `AuditoriaAsistencia` | `ASISTENCIA_GUARDADA`, `SESION_CANCELADA`, `OPERACION_RECHAZADA`, `ERROR_OPERACION` | `INFO` para asistencia guardada; `WARN` para cancelaciones de clase e intentos rechazados por regla o permiso; `ERROR` solo ante fallos inesperados |

Cada línea incluye únicamente identificadores técnicos (`pago`, `mensualidad`, `sesion`, `grupo`, `alumno`),
el `usuario` autenticado y el `idPeticion` del MDC, sin exponer datos personales sensibles ni trazas internas.



