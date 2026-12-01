package com.utp.gajog.mantenimiento;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.utp.gajog.enums.EstadoMensualidad;
import com.utp.gajog.model.Mensualidad;
import com.utp.gajog.monitoreo.MonitoreoService;
import com.utp.gajog.repository.MensualidadRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.scheduling.annotation.Scheduled;

/** Pruebas de las tareas programadas (cron jobs) del mantenimiento. */
class TareasProgramadasTest {

    @TempDir
    Path temporal;

    private TareasProgramadas crear(MensualidadRepository repo, DataSource ds) {
        SimpleMeterRegistry registro = new SimpleMeterRegistry();
        return new TareasProgramadas(
                new RespaldoBaseDatosService(ds, registro, temporal.toString(), 7),
                new MonitoreoService(ds, registro, temporal.toString()),
                repo, "America/Lima");
    }

    @Test
    void marcaComoVencidasLasMensualidadesPendientesAtrasadas() {
        MensualidadRepository repo = mock(MensualidadRepository.class);
        Mensualidad atrasada = new Mensualidad();
        atrasada.setEstado(EstadoMensualidad.PENDIENTE);
        when(repo.findByEstadoAndFechaVencimientoBefore(eq(EstadoMensualidad.PENDIENTE), any(LocalDate.class)))
                .thenReturn(List.of(atrasada));

        crear(repo, mock(DataSource.class)).marcarMensualidadesVencidas();

        assertEquals(EstadoMensualidad.VENCIDA, atrasada.getEstado());
        verify(repo).saveAll(List.of(atrasada));
    }

    @Test
    void laVerificacionDeSaludNoFallaAunqueLaBaseEsteCaida() throws Exception {
        DataSource caida = mock(DataSource.class);
        when(caida.getConnection()).thenThrow(new SQLException("sin conexión"));
        assertDoesNotThrow(() -> crear(mock(MensualidadRepository.class), caida).verificarSalud());
    }

    @Test
    void cadaTareaTieneSuExpresionCronConfigurable() throws Exception {
        for (String metodo : List.of("respaldoDiario", "verificarSalud", "marcarMensualidadesVencidas")) {
            Scheduled programada = TareasProgramadas.class.getMethod(metodo).getAnnotation(Scheduled.class);
            assertNotNull(programada, metodo + " debe estar programada");
            assertTrue(programada.cron().startsWith("${gajog."), metodo + " usa un cron de application.properties");
            assertTrue(programada.zone().contains("gajog.tareas.zona"), metodo + " usa la zona horaria de Lima");
        }
    }
}
