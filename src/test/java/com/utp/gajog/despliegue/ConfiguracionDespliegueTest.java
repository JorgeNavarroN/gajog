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
    void existenLosScriptsDeMantenimientoYDespliegue() throws Exception {
        for (String script : new String[] {
                "scripts/BACKUP BD.ps1", "scripts/BACKUP PROYECTO.ps1",
                "despliegue/windows/generar-war.ps1", "despliegue/windows/desplegar-tomcat.ps1",
                "despliegue/windows/verificar-salud.ps1", "despliegue/windows/comun.ps1",
                "despliegue/tomcat/setenv.bat.example", "src/main/resources/logback-spring.xml",
                "database/migrations/mejoras-mensualidades-asistencia.sql"}) {
            assertTrue(Files.exists(Path.of(script)), "Falta " + script);
        }
        try (var archivos = Files.list(Path.of("scripts"))) {
            assertTrue(archivos.filter(Files::isRegularFile).count() == 2);
        }
        assertFalse(Files.exists(Path.of("scripts/linux")));
    }

    @Test
    void elBackupReutilizaLaConexionConfiguradaYCorreCadaCincoMinutos() throws Exception {
        String respaldo = leer("scripts/BACKUP BD.ps1");
        assertTrue(respaldo.contains("Leer-ConexionBD"));
        assertTrue(respaldo.contains("--single-transaction"));
        assertTrue(respaldo.contains("--events"));
        assertTrue(respaldo.contains("New-TimeSpan -Minutes 5"));
        assertTrue(leer("scripts/BACKUP PROYECTO.ps1").contains("New-TimeSpan -Minutes 5"));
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
