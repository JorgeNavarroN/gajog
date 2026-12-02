package com.utp.gajog.mantenimiento;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Pruebas del respaldo automático de la base de datos (mantenimiento). */
class RespaldoBaseDatosServiceTest {

    @TempDir
    Path carpeta;

    private RespaldoBaseDatosService servicio(DataSource ds, SimpleMeterRegistry registro) {
        return new RespaldoBaseDatosService(ds, registro, carpeta.toString(), 7);
    }

    @Test
    void convierteValoresEnLiteralesSqlSeguros() {
        assertEquals("NULL", RespaldoBaseDatosService.valorSql(null));
        assertEquals("15", RespaldoBaseDatosService.valorSql(15));
        assertEquals("1", RespaldoBaseDatosService.valorSql(true));
        assertEquals("150.00", RespaldoBaseDatosService.valorSql(new BigDecimal("150.00")));
        assertEquals("100", RespaldoBaseDatosService.valorSql(new BigDecimal("1E+2")));
        assertEquals("X'0aff'", RespaldoBaseDatosService.valorSql(new byte[] {0x0a, (byte) 0xff}));
    }

    @Test
    void escapaComillasYBarrasParaEvitarInyeccionEnElRespaldo() {
        assertEquals("'O\\'Brien'", RespaldoBaseDatosService.valorSql("O'Brien"));
        assertEquals("'a\\\\b'", RespaldoBaseDatosService.valorSql("a\\b"));
        assertEquals("'linea1\\nlinea2'", RespaldoBaseDatosService.valorSql("linea1\nlinea2"));
        assertEquals("'x\\'); DROP TABLE alumnos; --'",
                RespaldoBaseDatosService.valorSql("x'); DROP TABLE alumnos; --"));
    }

    @Test
    void retencionBorraSoloRespaldosAntiguos() throws Exception {
        Path viejo = Files.writeString(carpeta.resolve("gajog_20260101_020000.sql.gz"), "viejo");
        Path nuevo = Files.writeString(carpeta.resolve("gajog_20261130_020000.sql.gz"), "nuevo");
        Path ajeno = Files.writeString(carpeta.resolve("notas.txt"), "no tocar");
        Files.setLastModifiedTime(viejo, FileTime.from(Instant.now().minus(Duration.ofDays(30))));
        Files.setLastModifiedTime(ajeno, FileTime.from(Instant.now().minus(Duration.ofDays(30))));

        int borrados = servicio(mock(DataSource.class), new SimpleMeterRegistry()).aplicarRetencion();

        assertEquals(1, borrados);
        assertFalse(Files.exists(viejo));
        assertTrue(Files.exists(nuevo));
        assertTrue(Files.exists(ajeno), "Solo se borran archivos de respaldo");
    }

    @Test
    void listaLosRespaldosDelMasNuevoAlMasAntiguo() throws Exception {
        Files.writeString(carpeta.resolve("gajog_20261128_020000.sql.gz"), "a");
        Files.writeString(carpeta.resolve("gajog_20261130_020000.sql.gz"), "b");
        Files.writeString(carpeta.resolve("gajog_20261129_020000.sql.gz"), "c");

        List<Path> archivos = servicio(mock(DataSource.class), new SimpleMeterRegistry()).listarArchivos();

        assertEquals("gajog_20261130_020000.sql.gz", archivos.getFirst().getFileName().toString());
        assertEquals(3, archivos.size());
    }

    @Test
    void siLaBaseNoRespondeRegistraElFalloSinRomperLaAplicacion() throws Exception {
        DataSource caida = mock(DataSource.class);
        when(caida.getConnection()).thenThrow(new SQLException("Conexión rechazada"));
        SimpleMeterRegistry registro = new SimpleMeterRegistry();
        RespaldoBaseDatosService servicio = servicio(caida, registro);

        ResultadoRespaldo resultado = servicio.respaldar("MANUAL");

        assertFalse(resultado.exitoso());
        assertNotNull(servicio.ultimoResultado());
        assertEquals(1.0, registro.counter("gajog.respaldos", "resultado", "fallido").count());
        assertTrue(servicio.listarArchivos().isEmpty(), "No debe quedar un archivo incompleto");
    }

    @Test
    void muestraElTamanoEnUnidadesLegibles() {
        assertEquals("512 B", new ResultadoRespaldo(null, true, "a", 1, 1, 512, 1, "M", "").tamanoLegible());
        assertEquals("2.0 KB", new ResultadoRespaldo(null, true, "a", 1, 1, 2048, 1, "M", "").tamanoLegible()
                .replace(',', '.'));
    }
}
