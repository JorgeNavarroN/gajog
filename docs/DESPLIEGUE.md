# GAJOG TKD — Despliegue del proyecto (archivo WAR en Apache Tomcat)

## 1. ¿Qué es el archivo WAR?

Un **WAR** (*Web Application Archive*) es un archivo comprimido con todo lo que
necesita la aplicación web para ejecutarse en un servidor de aplicaciones Java:

```
gajog.war
├── WEB-INF/classes/        clases compiladas (.class), plantillas Thymeleaf,
│                           CSS/JS, application.properties, application-prod.properties
├── WEB-INF/lib/            librerías (Spring, Hibernate, MySQL Connector, POI...)
├── WEB-INF/lib-provided/   Tomcat embebido (Tomcat externo lo ignora)
└── META-INF/MANIFEST.MF    datos del empaquetado
```

Al copiarlo en la carpeta `webapps` de Tomcat, el servidor lo descomprime y
publica el sistema en `http://servidor:8080/gajog`.

## 2. Cambios realizados para generarlo

| Archivo | Cambio | Para qué |
|---|---|---|
| `build.gradle` | `id 'war'` | Activa el empaquetado WAR en Gradle |
| `build.gradle` | `providedRuntime 'spring-boot-starter-tomcat'` | Tomcat lo pone el servidor; no se duplica dentro del WAR |
| `build.gradle` | `bootWar { archiveFileName = 'gajog.war' }` | Nombre fijo → Tomcat lo publica en `/gajog` |
| `build.gradle` | `exclude '**/application-local.properties'` | Las contraseñas locales nunca viajan en el WAR (A02) |
| `pom.xml` (nuevo) | `<packaging>war</packaging>`, Tomcat `provided`, `packagingExcludes` | Mismo WAR construido con **Maven** |
| `mvnw` / `mvnw.cmd` (nuevos) | Maven Wrapper | Compilar con Maven sin instalarlo |
| `GajogApplication.java` | `extends SpringBootServletInitializer` + `configure(...)` | Tomcat externo puede arrancar Spring Boot |
| `application-prod.properties` (nuevo) | Perfil de producción | Ver sección 4 |
| `logback-spring.xml` (nuevo) | Ruta de logs configurable | Los logs van a la carpeta de Tomcat |

Las plantillas usan siempre `th:href="@{/...}"` y `th:action="@{/...}"`, por eso
los enlaces funcionan aunque el sistema esté en `/gajog` y no en `/`.

## 3. Cómo generar el WAR

Con Gradle (requiere el JDK 25 para ejecutar Gradle):

```bash
export JAVA_HOME="/c/Program Files/Eclipse Adoptium/jdk-25.0.5.8-hotspot"   # Git Bash
./gradlew clean test bootWar
# Resultado: build/libs/gajog.war
```

Con Maven:

```bash
./mvnw clean package          # Git Bash / Linux
mvnw.cmd clean package        # CMD / PowerShell
# Resultado: target/gajog.war
```

Con el script (ejecuta las pruebas, genera el WAR y guarda una copia fechada con SHA-256):

```powershell
powershell -ExecutionPolicy Bypass -File scripts\windows\generar-war.ps1
```

Si alguna prueba falla, **el WAR no se genera** (calidad antes del despliegue).

## 4. Archivos que se deben modificar en producción

| Archivo | Dónde | Qué se configura |
|---|---|---|
| `<TOMCAT>/bin/setenv.bat` (o `setenv.sh`) | Servidor | `SPRING_PROFILES_ACTIVE=prod`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `GAJOG_LOGS`, `GAJOG_RESPALDOS`, memoria `-Xmx`. Plantilla: `despliegue/tomcat/setenv.bat.example` |
| `<TOMCAT>/conf/server.xml` | Servidor | Puerto 8080, compresión gzip y `server="GAJOG"` (oculta la versión). Plantilla: `despliegue/tomcat/server-compresion.xml.example` |
| `<TOMCAT>/conf/tomcat-users.xml` | Servidor | Usuario del Manager de Tomcat (solo si se usa el Manager web) |
| `application-prod.properties` | Proyecto | `ddl-auto=none` (no cambia tablas), sin datos de prueba, caché de plantillas, cookie `secure` con HTTPS, retención de respaldos 15 días |
| `application.properties` | Proyecto | Valores comunes; las credenciales llegan por variables de entorno |

Diferencias entre desarrollo y producción:

| Propiedad | Desarrollo (`bootRun`) | Producción (Tomcat, perfil `prod`) |
|---|---|---|
| Base de datos | `application-local.properties` | Variables de entorno del servidor |
| `spring.jpa.hibernate.ddl-auto` | `update` | `none` |
| Datos y usuarios de prueba | Sí | No |
| Caché de plantillas | No | Sí |
| Ruta | `http://localhost:8080/` | `http://servidor:8080/gajog/` |

## 5. Pasos de despliegue en Tomcat 11

1. Instalar **JDK 25** y descargar **Apache Tomcat 11** (Spring Boot 4 usa Jakarta EE 11 / Servlet 6.1).
2. Copiar `despliegue/tomcat/setenv.bat.example` a `<TOMCAT>\bin\setenv.bat` y completar los datos de TiDB.
3. Generar el WAR (sección 3).
4. Desplegar con el script, que detiene Tomcat, guarda el WAR anterior (para volver atrás), copia el nuevo, inicia Tomcat y comprueba la salud:

   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts\windows\desplegar-tomcat.ps1 -Tomcat "C:\tomcat\apache-tomcat-11.0.x"
   ```

5. Abrir `http://localhost:8080/gajog` y `http://localhost:8080/gajog/actuator/health` (debe decir `UP`).

**Volver a la versión anterior (rollback):** copiar el WAR de `<TOMCAT>\webapps-respaldo\` a `webapps\gajog.war`.
