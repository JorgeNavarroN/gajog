package com.utp.gajog.mantenimiento;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * MANTENIMIENTO: respaldo de la base de datos desde la propia aplicación.
 *
 * <p>Genera un archivo {@code Respaldos/gajog_AAAAMMDD_HHMMSS.sql.gz} con la
 * estructura (CREATE TABLE) y los datos (INSERT) de todas las tablas. Funciona
 * con MySQL y con TiDB Cloud sin instalar programas extra. Después borra los
 * respaldos más antiguos que la retención configurada.
 *
 * <p>Restaurar: descomprimir el .gz y ejecutar el .sql en MySQL Workbench o con
 * {@code scripts/BACKUP BD.ps1 -Restaurar}.
 */
@Service
public class RespaldoBaseDatosService {

    private static final Logger log = LoggerFactory.getLogger("MANTENIMIENTO");
    private static final DateTimeFormatter FORMATO_ARCHIVO =
            DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    static final String PREFIJO = "gajog_";
    static final String EXTENSION = ".sql.gz";

    private final DataSource dataSource;
    private final MeterRegistry registro;
    private final Path carpeta;
    private final int diasRetencion;
    private final ReentrantLock enCurso = new ReentrantLock();
    private final AtomicReference<ResultadoRespaldo> ultimo = new AtomicReference<>();

    public RespaldoBaseDatosService(DataSource dataSource, MeterRegistry registro,
            @Value("${gajog.respaldo.carpeta:Respaldos}") String carpeta,
            @Value("${gajog.respaldo.dias-retencion:7}") int diasRetencion) {
        this.dataSource = dataSource;
        this.registro = registro;
        this.carpeta = Path.of(carpeta).toAbsolutePath();
        this.diasRetencion = diasRetencion;
    }

    /** Ejecuta un respaldo completo. Nunca lanza excepción: devuelve el resultado. */
    public ResultadoRespaldo respaldar(String origen) {
        if (!enCurso.tryLock()) {
            log.warn("RESPALDO omitido: ya hay otro respaldo en curso");
            return new ResultadoRespaldo(LocalDateTime.now(), false, null, 0, 0, 0, 0,
                    origen, "Ya hay un respaldo en curso");
        }
        Timer.Sample muestra = Timer.start(registro);
        long inicio = System.currentTimeMillis();
        Path archivo = carpeta.resolve(PREFIJO + LocalDateTime.now().format(FORMATO_ARCHIVO) + EXTENSION);
        try {
            Files.createDirectories(carpeta);
            int[] tablas = {0};
            long filas;
            try (Connection conexion = dataSource.getConnection();
                 Writer salida = new BufferedWriter(new OutputStreamWriter(
                         new GZIPOutputStream(Files.newOutputStream(archivo)), StandardCharsets.UTF_8))) {
                filas = esH2(conexion) ? volcarH2(conexion, salida, tablas) : volcar(conexion, salida, tablas);
            }
            long ms = System.currentTimeMillis() - inicio;
            ResultadoRespaldo resultado = new ResultadoRespaldo(LocalDateTime.now(), true,
                    archivo.getFileName().toString(), tablas[0], filas, Files.size(archivo), ms,
                    origen, "Respaldo completo");
            log.info("RESPALDO_OK origen={} archivo={} tablas={} filas={} tamano={} duracion={}ms",
                    origen, resultado.archivo(), tablas[0], filas, resultado.tamanoLegible(), ms);
            int borrados = aplicarRetencion();
            if (borrados > 0) {
                log.info("RESPALDO retencion: se borraron {} respaldos de más de {} días", borrados, diasRetencion);
            }
            registro.counter("gajog.respaldos", "resultado", "exitoso").increment();
            ultimo.set(resultado);
            return resultado;
        } catch (IOException | SQLException | RuntimeException e) {
            long ms = System.currentTimeMillis() - inicio;
            borrarSilencioso(archivo);
            log.error("RESPALDO_FALLIDO origen={} motivo={}", origen, e.getMessage(), e);
            registro.counter("gajog.respaldos", "resultado", "fallido").increment();
            ResultadoRespaldo resultado = new ResultadoRespaldo(LocalDateTime.now(), false, null,
                    0, 0, 0, ms, origen, "Error: " + e.getClass().getSimpleName());
            ultimo.set(resultado);
            return resultado;
        } finally {
            muestra.stop(registro.timer("gajog.respaldo.duracion"));
            enCurso.unlock();
        }
    }

    /** Escribe CREATE TABLE + INSERT de cada tabla. Devuelve el total de filas. */
    private long volcar(Connection conexion, Writer salida, int[] contadorTablas)
            throws SQLException, IOException {
        salida.write("-- Respaldo GAJOG TKD generado el " + LocalDateTime.now() + "\n");
        salida.write("-- Base de datos: " + conexion.getCatalog() + "\n");
        salida.write("SET NAMES utf8mb4;\nSET FOREIGN_KEY_CHECKS=0;\n\n");
        long totalFilas = 0;
        for (String tabla : listarTablas(conexion)) {
            contadorTablas[0]++;
            salida.write("-- ------------------------------------------------\n");
            salida.write("-- Tabla " + tabla + "\n");
            salida.write("DROP TABLE IF EXISTS `" + tabla + "`;\n");
            try (Statement st = conexion.createStatement();
                 ResultSet rs = st.executeQuery("SHOW CREATE TABLE `" + tabla + "`")) {
                if (rs.next()) {
                    salida.write(rs.getString(2) + ";\n\n");
                }
            }
            totalFilas += volcarDatos(conexion, salida, tabla);
            salida.write("\n");
        }
        salida.write("SET FOREIGN_KEY_CHECKS=1;\n");
        return totalFilas;
    }

    private static boolean esH2(Connection conexion) throws SQLException {
        return conexion.getMetaData().getDatabaseProductName().toUpperCase().contains("H2");
    }

    /** Perfil demo (H2): el propio motor genera el script con SCRIPT. */
    private long volcarH2(Connection conexion, Writer salida, int[] contadorTablas)
            throws SQLException, IOException {
        long sentencias = 0;
        try (Statement st = conexion.createStatement(); ResultSet rs = st.executeQuery("SCRIPT")) {
            while (rs.next()) {
                String linea = rs.getString(1);
                if (linea.startsWith("CREATE MEMORY TABLE") || linea.startsWith("CREATE CACHED TABLE")) {
                    contadorTablas[0]++;
                }
                if (linea.startsWith("INSERT")) {
                    sentencias++;
                }
                salida.write(linea + "\n");
            }
        }
        return sentencias;
    }

    private long volcarDatos(Connection conexion, Writer salida, String tabla)
            throws SQLException, IOException {
        long filas = 0;
        try (Statement st = conexion.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM `" + tabla + "`")) {
            ResultSetMetaData meta = rs.getMetaData();
            int columnas = meta.getColumnCount();
            StringBuilder cabecera = new StringBuilder("INSERT INTO `").append(tabla).append("` (");
            for (int i = 1; i <= columnas; i++) {
                cabecera.append(i > 1 ? ", " : "").append('`').append(meta.getColumnLabel(i)).append('`');
            }
            cabecera.append(") VALUES ");
            while (rs.next()) {
                StringBuilder fila = new StringBuilder(cabecera).append('(');
                for (int i = 1; i <= columnas; i++) {
                    if (i > 1) {
                        fila.append(", ");
                    }
                    Object valor = rs.getObject(i);
                    fila.append(valor instanceof java.util.Date || valor instanceof java.time.temporal.Temporal
                            ? valorSql(rs.getString(i)) : valorSql(valor));
                }
                salida.write(fila.append(");\n").toString());
                filas++;
            }
        }
        return filas;
    }

    private static List<String> listarTablas(Connection conexion) throws SQLException {
        List<String> tablas = new ArrayList<>();
        try (Statement st = conexion.createStatement();
             ResultSet rs = st.executeQuery("SHOW FULL TABLES WHERE Table_type = 'BASE TABLE'")) {
            while (rs.next()) {
                tablas.add(rs.getString(1));
            }
        }
        return tablas;
    }

    /** Convierte un valor Java en literal SQL seguro (escapa comillas y barras). */
    static String valorSql(Object valor) {
        if (valor == null) {
            return "NULL";
        }
        if (valor instanceof Boolean b) {
            return b ? "1" : "0";
        }
        if (valor instanceof java.math.BigDecimal d) {
            return d.toPlainString();
        }
        if (valor instanceof Number n) {
            return n.toString();
        }
        if (valor instanceof byte[] bytes) {
            if (bytes.length == 0) {
                return "''";
            }
            StringBuilder hex = new StringBuilder("X'");
            for (byte x : bytes) {
                hex.append(String.format("%02x", x));
            }
            return hex.append('\'').toString();
        }
        String texto = valor.toString();
        StringBuilder sb = new StringBuilder(texto.length() + 2).append('\'');
        for (char c : texto.toCharArray()) {
            switch (c) {
                case '\'' -> sb.append("\\'");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\0' -> sb.append("\\0");
                case '\u001a' -> sb.append("\\Z");
                default -> sb.append(c);
            }
        }
        return sb.append('\'').toString();
    }

    /** Borra los respaldos más antiguos que {@code diasRetencion}. */
    int aplicarRetencion() {
        Instant limite = Instant.now().minus(Duration.ofDays(diasRetencion));
        int borrados = 0;
        for (Path respaldo : listarArchivos()) {
            try {
                FileTime modificado = Files.getLastModifiedTime(respaldo);
                if (modificado.toInstant().isBefore(limite)) {
                    Files.delete(respaldo);
                    borrados++;
                }
            } catch (IOException e) {
                log.warn("RESPALDO no se pudo borrar {}: {}", respaldo.getFileName(), e.getMessage());
            }
        }
        return borrados;
    }

    /** Respaldos existentes, del más nuevo al más antiguo. */
    public List<Path> listarArchivos() {
        if (!Files.isDirectory(carpeta)) {
            return List.of();
        }
        try (Stream<Path> archivos = Files.list(carpeta)) {
            return archivos
                    .filter(p -> p.getFileName().toString().startsWith(PREFIJO)
                            && p.getFileName().toString().endsWith(EXTENSION))
                    .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed())
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    public ResultadoRespaldo ultimoResultado() {
        return ultimo.get();
    }

    public Path carpeta() {
        return carpeta;
    }

    public int diasRetencion() {
        return diasRetencion;
    }

    private static void borrarSilencioso(Path archivo) {
        try {
            Files.deleteIfExists(archivo);
        } catch (IOException ignorado) {
            // el archivo incompleto se borrará en la siguiente retención
        }
    }
}
