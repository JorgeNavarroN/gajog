package com.utp.gajog.monitoreo;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.io.File;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * MONITOREO: reúne las métricas clave del sistema para el panel /monitoreo y
 * para la verificación automática de salud.
 *
 * <p>Métricas clave y por qué importan para GAJOG:
 * <ul>
 *   <li>Base de datos activa y latencia: sin BD no hay matrículas, pagos ni torneos.</li>
 *   <li>Memoria, CPU, hilos y disco: recursos del servidor.</li>
 *   <li>Peticiones, tiempo promedio y máximo, lentas y errores 5xx: experiencia del usuario.</li>
 *   <li>Logins correctos/fallidos y accesos denegados: posibles ataques (A07, A01).</li>
 * </ul>
 */
@Service
public class MonitoreoService {

    private final DataSource dataSource;
    private final MeterRegistry registro;
    private final Path rutaLogs;
    private volatile boolean ultimaBdActiva = true;

    public MonitoreoService(DataSource dataSource, MeterRegistry registro,
            @Value("${gajog.logs.ruta:logs}") String rutaLogs) {
        this.dataSource = dataSource;
        this.registro = registro;
        this.rutaLogs = Path.of(rutaLogs);
        // Métrica propia: 1 si la base de datos respondió en la última revisión
        Gauge.builder("gajog.bd.activa", this, s -> s.ultimaBdActiva ? 1 : 0)
                .description("1 si la base de datos responde, 0 si no")
                .register(registro);
    }

    public EstadoSistema estadoActual() {
        // Base de datos
        long inicio = System.nanoTime();
        boolean bdActiva;
        String producto = "-";
        try (Connection conexion = dataSource.getConnection()) {
            bdActiva = conexion.isValid(3);
            producto = conexion.getMetaData().getDatabaseProductName() + " "
                    + conexion.getMetaData().getDatabaseProductVersion();
        } catch (Exception e) {
            bdActiva = false;
        }
        long latencia = (System.nanoTime() - inicio) / 1_000_000;
        ultimaBdActiva = bdActiva;

        // Memoria, CPU, hilos
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        long usadaMb = heap.getUsed() / (1024 * 1024);
        long maxima = heap.getMax() > 0 ? heap.getMax() : heap.getCommitted();
        long maximaMb = maxima / (1024 * 1024);
        int memoriaPct = maxima > 0 ? (int) Math.round(heap.getUsed() * 100.0 / maxima) : 0;
        double cpu = valorGauge("process.cpu.usage") * 100;
        int hilos = ManagementFactory.getThreadMXBean().getThreadCount();

        // Disco
        File raiz = rutaLogs.toAbsolutePath().getRoot().toFile();
        long libre = raiz.getUsableSpace();
        long total = raiz.getTotalSpace();
        int discoPct = total > 0 ? (int) Math.round(libre * 100.0 / total) : 0;

        // Peticiones HTTP (Micrometer: http.server.requests)
        long peticiones = 0;
        double totalMs = 0;
        double maxMs = 0;
        for (Timer t : registro.find("http.server.requests").timers()) {
            peticiones += t.count();
            totalMs += t.totalTime(TimeUnit.MILLISECONDS);
            maxMs = Math.max(maxMs, t.max(TimeUnit.MILLISECONDS));
        }
        double promedio = peticiones > 0 ? totalMs / peticiones : 0;

        return new EstadoSistema(LocalDateTime.now(), bdActiva, latencia, producto,
                (int) valorGauge("hikaricp.connections.active"),
                (int) valorGauge("hikaricp.connections.idle"),
                usadaMb, maximaMb, memoriaPct, redondear(cpu), hilos,
                libre / (1024L * 1024 * 1024), discoPct,
                legible(Duration.ofMillis(ManagementFactory.getRuntimeMXBean().getUptime())),
                System.getProperty("java.version"),
                peticiones, redondear(promedio), redondear(maxMs),
                (long) contador("gajog.peticiones.lentas", null, null),
                (long) contador("gajog.peticiones.errores", null, null),
                (long) contador("gajog.login", "resultado", "correcto"),
                (long) contador("gajog.login", "resultado", "fallido"),
                (long) contador("gajog.acceso.denegado", null, null));
    }

    /** Últimas líneas de uno de los archivos de log permitidos. */
    public List<String> ultimasLineas(String archivo, int cantidad) {
        String permitido = switch (archivo) {
            case "seguridad" -> "seguridad.log";
            case "errores" -> "errores.log";
            default -> "gajog.log";
        };
        return LectorLog.ultimasLineas(rutaLogs.resolve(permitido), cantidad);
    }

    private double valorGauge(String nombre) {
        Gauge gauge = registro.find(nombre).gauge();
        if (gauge == null) {
            return 0;
        }
        double valor = gauge.value();
        return Double.isNaN(valor) ? 0 : valor;
    }

    private double contador(String nombre, String tag, String valor) {
        var busqueda = registro.find(nombre);
        if (tag != null) {
            busqueda = busqueda.tag(tag, valor);
        }
        Counter c = busqueda.counter();
        return c == null ? 0 : c.count();
    }

    private static double redondear(double v) {
        return Math.round(v * 10) / 10.0;
    }

    static String legible(Duration d) {
        long dias = d.toDays();
        long horas = d.toHoursPart();
        long minutos = d.toMinutesPart();
        if (dias > 0) {
            return dias + " d " + horas + " h " + minutos + " min";
        }
        if (horas > 0) {
            return horas + " h " + minutos + " min";
        }
        return minutos + " min " + d.toSecondsPart() + " s";
    }
}
