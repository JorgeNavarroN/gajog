package com.utp.gajog.monitoreo;

import java.time.LocalDateTime;

/**
 * Fotografía del estado del sistema en un momento dado (panel /monitoreo).
 */
public record EstadoSistema(
        LocalDateTime fecha,
        // Salud
        boolean baseDatosActiva,
        long latenciaBdMs,
        String baseDatosProducto,
        int conexionesActivas,
        int conexionesLibres,
        // Recursos
        long memoriaUsadaMb,
        long memoriaMaximaMb,
        int memoriaPorcentaje,
        double cpuPorcentaje,
        int hilos,
        long discoLibreGb,
        int discoLibrePorcentaje,
        String tiempoActivo,
        String versionJava,
        // Rendimiento HTTP
        long peticiones,
        double tiempoPromedioMs,
        double tiempoMaximoMs,
        long peticionesLentas,
        long errores5xx,
        // Seguridad
        long loginsCorrectos,
        long loginsFallidos,
        long accesosDenegados) {

    /** Semáforo general: OK, ADVERTENCIA o CRITICO. */
    public String estadoGeneral() {
        if (!baseDatosActiva) {
            return "CRITICO";
        }
        if (memoriaPorcentaje >= 90 || discoLibrePorcentaje <= 10 || tiempoPromedioMs >= 1000) {
            return "ADVERTENCIA";
        }
        return "OK";
    }
}
