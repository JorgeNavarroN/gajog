package com.utp.gajog;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.support.SpringBootServletInitializer;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Punto de entrada del sistema GAJOG TKD.
 *
 * <p>Despliegue: al extender {@link SpringBootServletInitializer} el mismo
 * proyecto funciona de dos formas:
 * <ul>
 *   <li>En desarrollo con {@code gradlew bootRun} (Tomcat embebido).</li>
 *   <li>En producción como archivo {@code gajog.war} dentro de Apache Tomcat,
 *       que llama a {@link #configure(SpringApplicationBuilder)}.</li>
 * </ul>
 *
 * <p>Mantenimiento: {@link EnableScheduling} activa las tareas programadas
 * (respaldo diario, verificación de salud y mensualidades vencidas).
 */
@SpringBootApplication
@EnableScheduling
public class GajogApplication extends SpringBootServletInitializer {

    @Override
    protected SpringApplicationBuilder configure(SpringApplicationBuilder aplicacion) {
        return aplicacion.sources(GajogApplication.class);
    }

    public static void main(String[] args) {
        SpringApplication.run(GajogApplication.class, args);
    }

}
