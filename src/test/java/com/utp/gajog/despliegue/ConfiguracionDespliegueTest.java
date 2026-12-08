package com.utp.gajog.despliegue;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.utp.gajog.GajogApplication;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.servlet.support.SpringBootServletInitializer;

/** Pruebas de la configuración de despliegue (WAR + perfil de producción). */
class ConfiguracionDespliegueTest {

    private static String leer(String ruta) throws Exception {
        return Files.readString(Path.of(ruta));
    }

    @Test
    void laAplicacionPuedeArrancarDentroDeTomcat() {
        assertTrue(SpringBootServletInitializer.class.isAssignableFrom(GajogApplication.class));
    }

    @Test
    void gradleYMavenGeneranUnWarSinCredencialesLocales() throws Exception {
        String gradle = leer("build.gradle");
        assertTrue(gradle.contains("id 'war'"));
        assertTrue(gradle.contains("archiveFileName = 'gajog.war'"));
        assertTrue(gradle.contains("exclude '**/application-local.properties'"));
        assertTrue(gradle.contains("providedRuntime('org.apache.tomcat.embed:tomcat-embed-core')"));

        String maven = leer("pom.xml");
        assertTrue(maven.contains("<packaging>war</packaging>"));
        assertTrue(maven.contains("<finalName>gajog</finalName>"));
        assertTrue(maven.contains("application-local.properties"));
    }

    @Test
    void elPerfilDeProduccionEsSeguro() throws Exception {
        String prod = leer("src/main/resources/application-prod.properties");
        assertTrue(prod.contains("spring.datasource.password=${DB_PASSWORD}"));
        assertTrue(prod.contains("spring.jpa.hibernate.ddl-auto=none"));
        assertTrue(prod.contains("gajog.datos-prueba.enabled=false"));
        assertTrue(prod.contains("spring.thymeleaf.cache=true"));
        assertFalse(prod.contains("tidbcloud.com"), "No debe haber servidores reales en el repositorio");
    }

    @Test
    void existenLosScriptsDeMantenimientoYDespliegue() {
        for (String script : new String[] {
                "scripts/windows/respaldo-bd.ps1", "scripts/windows/restaurar-bd.ps1",
                "scripts/windows/generar-war.ps1", "scripts/windows/desplegar-tomcat.ps1",
                "scripts/windows/verificar-salud.ps1", "scripts/windows/programar-tareas.ps1",
                "scripts/linux/respaldo-bd.sh", "scripts/linux/crontab.txt",
                "despliegue/tomcat/setenv.bat.example", "src/main/resources/logback-spring.xml",
                "scripts/windows/backup-bd.bat", "scripts/windows/backup-proyecto.bat",
                "scripts/windows/programar-backups.bat", "scripts/sql/jobs-mysql.sql",
                "scripts/linux/backup.bash", "scripts/linux/backup-proyecto.bash"}) {
            assertTrue(Files.exists(Path.of(script)), "Falta " + script);
        }
    }

    @Test
    void elBackupReutilizaLaConexionConfiguradaYCorreCadaCincoMinutos() throws Exception {
        String bat = leer("scripts/windows/backup-bd.bat");
        assertTrue(bat.contains("respaldo-bd.ps1"));
        assertFalse(bat.contains("DB_HOST=localhost"));
        String respaldo = leer("scripts/windows/respaldo-bd.ps1");
        assertTrue(respaldo.contains("Leer-ConexionBD"));
        assertTrue(respaldo.contains("--single-transaction"));
        assertTrue(respaldo.contains("--events"));
        String programar = leer("scripts/windows/programar-backups.bat");
        assertTrue(programar.contains("/sc minute /mo 5"));
        assertTrue(leer("scripts/sql/jobs-mysql.sql").contains("CREATE EVENT"));
    }

    @Test
    void losLogsTienenArchivosSeparadosPorTipo() throws Exception {
        String logback = leer("src/main/resources/logback-spring.xml");
        assertTrue(logback.contains("gajog.log"));
        assertTrue(logback.contains("seguridad.log"));
        assertTrue(logback.contains("errores.log"));
        assertTrue(logback.contains("<format>ecs</format>"));
    }
}
