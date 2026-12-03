package com.utp.gajog.mantenimiento;

import com.utp.gajog.enums.EstadoMensualidad;
import com.utp.gajog.model.Mensualidad;
import com.utp.gajog.monitoreo.EstadoSistema;
import com.utp.gajog.monitoreo.MonitoreoService;
import com.utp.gajog.repository.MensualidadRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * MANTENIMIENTO: tareas automáticas (cron jobs) del sistema.
 *
 * <p>Los horarios se configuran en application.properties con expresiones cron
 * de Spring (segundo minuto hora día mes día-semana). Se pueden ver en vivo en
 * {@code /actuator/scheduledtasks}.
 *
 * <table>
 *   <caption>Tareas programadas</caption>
 *   <tr><th>Tarea</th><th>Cron por defecto</th><th>Qué hace</th></tr>
 *   <tr><td>respaldoDiario</td><td>0 0 2 * * *</td><td>Respaldo de la BD a las 02:00</td></tr>
 *   <tr><td>verificarSalud</td><td>0 *&#47;5 * * * *</td><td>Revisa BD, memoria y disco cada 5 min</td></tr>
 *   <tr><td>marcarMensualidadesVencidas</td><td>0 30 0 * * *</td><td>Pasa a VENCIDA lo no pagado a tiempo</td></tr>
 * </table>
 */
@Component
public class TareasProgramadas {

    private static final Logger log = LoggerFactory.getLogger("MANTENIMIENTO");

    private final RespaldoBaseDatosService respaldos;
    private final MonitoreoService monitoreo;
    private final MensualidadRepository mensualidades;
    private final ZoneId zona;

    public TareasProgramadas(RespaldoBaseDatosService respaldos, MonitoreoService monitoreo,
            MensualidadRepository mensualidades,
            @Value("${gajog.tareas.zona:America/Lima}") String zona) {
        this.respaldos = respaldos;
        this.monitoreo = monitoreo;
        this.mensualidades = mensualidades;
        this.zona = ZoneId.of(zona);
    }

    /** Respaldo automático de la base de datos. */
    @Scheduled(cron = "${gajog.respaldo.cron:0 0 2 * * *}", zone = "${gajog.tareas.zona:America/Lima}")
    public void respaldoDiario() {
        log.info("TAREA respaldoDiario iniciada");
        respaldos.respaldar("AUTOMATICO");
    }

    /** Revisa que la base de datos responda y que haya memoria y disco suficientes. */
    @Scheduled(cron = "${gajog.salud.cron:0 */5 * * * *}", zone = "${gajog.tareas.zona:America/Lima}")
    public void verificarSalud() {
        EstadoSistema estado = monitoreo.estadoActual();
        String resumen = String.format("bd=%s (%d ms) memoria=%d%% disco_libre=%d%% hilos=%d",
                estado.baseDatosActiva() ? "UP" : "DOWN", estado.latenciaBdMs(),
                estado.memoriaPorcentaje(), estado.discoLibrePorcentaje(), estado.hilos());
        if (!estado.baseDatosActiva()) {
            log.error("SALUD ALERTA base de datos sin respuesta: {}", resumen);
        } else if (estado.memoriaPorcentaje() >= 90 || estado.discoLibrePorcentaje() <= 10) {
            log.warn("SALUD ADVERTENCIA recursos bajos: {}", resumen);
        } else {
            log.info("SALUD OK {}", resumen);
        }
    }

    /** Marca como VENCIDA cada mensualidad PENDIENTE cuya fecha de pago ya pasó. */
    @Scheduled(cron = "${gajog.mensualidades.cron:0 30 0 * * *}", zone = "${gajog.tareas.zona:America/Lima}")
    @Transactional
    public void marcarMensualidadesVencidas() {
        LocalDate hoy = LocalDate.now(zona);
        List<Mensualidad> vencidas = mensualidades
                .findByEstadoAndFechaVencimientoBefore(EstadoMensualidad.PENDIENTE, hoy);
        vencidas.forEach(m -> m.setEstado(EstadoMensualidad.VENCIDA));
        mensualidades.saveAll(vencidas);
        log.info("TAREA mensualidadesVencidas: {} mensualidades pasaron a VENCIDA", vencidas.size());
    }
}
