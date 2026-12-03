package com.utp.gajog.monitoreo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Pruebas de las métricas clave del panel de monitoreo. */
class MonitoreoServiceTest {

    @TempDir
    Path logs;

    private static DataSource baseActiva() throws SQLException {
        DataSource ds = mock(DataSource.class);
        Connection conexion = mock(Connection.class);
        DatabaseMetaData meta = mock(DatabaseMetaData.class);
        when(ds.getConnection()).thenReturn(conexion);
        when(conexion.isValid(anyInt())).thenReturn(true);
        when(conexion.getMetaData()).thenReturn(meta);
        when(meta.getDatabaseProductName()).thenReturn("MySQL");
        when(meta.getDatabaseProductVersion()).thenReturn("8.0.11-TiDB");
        return ds;
    }

    @Test
    void reportaLaBaseDeDatosActivaYLosRecursos() throws Exception {
        SimpleMeterRegistry registro = new SimpleMeterRegistry();
        EstadoSistema estado = new MonitoreoService(baseActiva(), registro, logs.toString()).estadoActual();

        assertTrue(estado.baseDatosActiva());
        assertEquals("MySQL 8.0.11-TiDB", estado.baseDatosProducto());
        assertTrue(estado.memoriaMaximaMb() > 0);
        assertTrue(estado.hilos() > 0);
        assertEquals(1.0, registro.get("gajog.bd.activa").gauge().value());
    }

    @Test
    void siLaBaseDeDatosCaeElEstadoEsCritico() throws Exception {
        DataSource caida = mock(DataSource.class);
        when(caida.getConnection()).thenThrow(new SQLException("timeout"));
        SimpleMeterRegistry registro = new SimpleMeterRegistry();

        EstadoSistema estado = new MonitoreoService(caida, registro, logs.toString()).estadoActual();

        assertFalse(estado.baseDatosActiva());
        assertEquals("CRITICO", estado.estadoGeneral());
        assertEquals(0.0, registro.get("gajog.bd.activa").gauge().value());
    }

    @Test
    void cuentaLoginsYAccesosDenegados() throws Exception {
        SimpleMeterRegistry registro = new SimpleMeterRegistry();
        MetricasSeguridadListener metricas = new MetricasSeguridadListener(registro);
        metricas.alFallarLogin(null);
        metricas.alFallarLogin(null);
        metricas.alIniciarSesion(null);

        EstadoSistema estado = new MonitoreoService(baseActiva(), registro, logs.toString()).estadoActual();

        assertEquals(1, estado.loginsCorrectos());
        assertEquals(2, estado.loginsFallidos());
    }

    @Test
    void muestraLasUltimasLineasSoloDeLosLogsPermitidos() throws Exception {
        Files.write(logs.resolve("gajog.log"),
                IntStream.rangeClosed(1, 100).mapToObj(i -> "linea " + i).toList());
        MonitoreoService servicio = new MonitoreoService(baseActiva(), new SimpleMeterRegistry(), logs.toString());

        List<String> ultimas = servicio.ultimasLineas("general", 3);
        assertEquals(List.of("linea 98", "linea 99", "linea 100"), ultimas);
        // Un nombre extraño no permite leer otros archivos del servidor
        assertEquals(ultimas, servicio.ultimasLineas("../../application-local.properties", 3));
    }

    @Test
    void expresaElTiempoActivoDeFormaLegible() {
        assertEquals("5 min 3 s", MonitoreoService.legible(Duration.ofSeconds(303)));
        assertEquals("2 h 10 min", MonitoreoService.legible(Duration.ofMinutes(130)));
        assertEquals("1 d 1 h 0 min", MonitoreoService.legible(Duration.ofHours(25)));
    }
}
