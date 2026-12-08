# GAJOG TKD — Sistema de gestión de la academia de taekwondo

Proyecto del curso **Integrador I: Sistemas Software** (UTP).

| Integrante | Módulo |
|---|---|
| Jorge Navarro Núñez | Matrícula, grupos, horarios y usuarios |
| Joaquín Jáuregui | Asistencia y mensualidades |
| Luis Alexander Castro Cancino | Exámenes de ascenso |
| Amir Santos | Torneos y competencias |

## Tecnologías

Java 25 · Spring Boot 4.1 (Web MVC, Data JPA, Security, Validation, Actuator) ·
Thymeleaf · MySQL / TiDB Cloud · Apache POI · JUnit 5 + Mockito + JaCoCo ·
Gradle y Maven · Apache Tomcat 11 · Logback · Micrometer / Prometheus.

## Arquitectura

```
navegador ──► Spring Security (login, roles, CSRF, cabeceras)
                 │
                 ▼
          controller ──► service ──► repository ──► TiDB Cloud (MySQL)
             │  DTO          │
             ▼               └─► monitoreo (métricas, logs)  ·  mantenimiento (cron, respaldos)
          Thymeleaf
```

## Ejecutar en desarrollo

1. Copiar `src/main/resources/application-example.properties` como
   `application-local.properties` y completar los datos de la base (no se sube a GitHub).
2. Para crear usuarios de prueba en una base de desarrollo, define `GAJOG_PASSWORD_INICIAL` con una contraseña de al menos 8 caracteres. El perfil `compartido` utiliza usuarios existentes.
3. Configurar `JAVA_HOME` con el JDK 25 instalado y ejecutar en Git Bash:

   ```bash
   ./gradlew bootRun
   ```

4. Abrir <http://localhost:8080>. Usuarios de prueba: `admin`, `recepcion`, `instructor`.

## Documentación de la entrega final

| Punto de la rúbrica | Documento |
|---|---|
| Construcción del producto final | [docs/OBJETIVOS.md](docs/OBJETIVOS.md) |
| Despliegue (WAR) | [docs/DESPLIEGUE.md](docs/DESPLIEGUE.md) |
| Monitoreo | [docs/MONITOREO.md](docs/MONITOREO.md) |
| Mantenimiento | [docs/MANTENIMIENTO.md](docs/MANTENIMIENTO.md) |

Comandos rápidos:

| Tarea | Comando |
|---|---|
| Pruebas + cobertura | `./gradlew test` → `build/reports/tests/test/index.html` y `build/reports/jacoco/test/html/index.html` |
| WAR con Gradle | `./gradlew bootWar` → `build/libs/gajog.war` |
| WAR con Maven | `./mvnw clean package` → `target/gajog.war` |
| Respaldos de mantenimiento | `scripts\BACKUP BD.ps1` y `scripts\BACKUP PROYECTO.ps1` |
| Panel de monitoreo | <http://localhost:8080/monitoreo> (administrador) |

## Actualizar la base compartida

Antes de usar la versión que registra anulaciones de pagos y cancelaciones de sesiones, aplicar la migración [mejoras-mensualidades-asistencia.sql](database/migrations/mejoras-mensualidades-asistencia.sql) al esquema que usa GAJOG. Con `ddl-auto=none`, arrancar la aplicación no actualiza las tablas.

Si Exámenes muestra un error y el log indica `Unknown column ... anulado_por`, revisar las columnas de `pagos`. Si la migración se aplicó parcialmente, agregar únicamente las columnas pendientes. En una base compartida, basta con que el administrador aplique esta migración una vez.
