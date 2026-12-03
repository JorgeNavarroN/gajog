package com.utp.gajog.mantenimiento;

import java.time.LocalDateTime;

/**
 * Resultado de un respaldo de la base de datos.
 *
 * @param fecha    cuándo terminó
 * @param exitoso  true si se generó el archivo
 * @param archivo  nombre del archivo generado (o null si falló)
 * @param tablas   cantidad de tablas respaldadas
 * @param filas    cantidad de filas respaldadas
 * @param bytes    tamaño del archivo comprimido
 * @param ms       duración en milisegundos
 * @param origen   AUTOMATICO (cron) o MANUAL (botón del panel)
 * @param mensaje  detalle o motivo del error
 */
public record ResultadoRespaldo(LocalDateTime fecha, boolean exitoso, String archivo,
        int tablas, long filas, long bytes, long ms, String origen, String mensaje) {

    public String tamanoLegible() {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        }
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
