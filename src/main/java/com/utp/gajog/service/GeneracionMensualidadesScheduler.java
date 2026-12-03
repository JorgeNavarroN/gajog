package com.utp.gajog.service;

import java.time.YearMonth;
import java.time.ZoneId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Tarea programada propia del módulo de Mensualidades.
 * Genera automáticamente las cuotas del mes actual el día 1 de cada mes
 * (configurable con gajog.mensualidades.generacion.cron) sin modificar TareasProgramadas.
 */
@Component
public class GeneracionMensualidadesScheduler {

    private static final Logger log = LoggerFactory.getLogger("MENSUALIDADES");

    private final MensualidadService mensualidadService;
    private final ZoneId zona;

    public GeneracionMensualidadesScheduler(
            MensualidadService mensualidadService,
            @Value("${gajog.tareas.zona:America/Lima}") String zona) {
        this.mensualidadService = mensualidadService;
        this.zona = ZoneId.of(zona);
    }

    /** Ejecuta la generación mensual idempotente del período actual. */
    @Scheduled(
            cron = "${gajog.mensualidades.generacion.cron:0 10 0 1 * *}",
            zone = "${gajog.tareas.zona:America/Lima}")
    public void generarCuotasDelMesActual() {
        YearMonth actual = YearMonth.now(zona);
        try {
            int creadas = mensualidadService.generarMensualidadesDelMes(actual);
            log.info("TAREA generarMensualidadesDelMes periodo={} creadas={}", actual, creadas);
        } catch (RuntimeException e) {
            AuditoriaMensualidades.error("GENERACION_AUTOMATICA", null, null, e);
        }
    }
}