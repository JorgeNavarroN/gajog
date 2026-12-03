package com.utp.gajog.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Auditoría estructurada del módulo de Asistencia (logger "ASISTENCIA").
 * Registra las operaciones de escritura únicamente después del commit de la transacción.
 */
public final class AuditoriaAsistencia {

    private static final Logger log = LoggerFactory.getLogger("ASISTENCIA");

    private AuditoriaAsistencia() {
    }

    public static void confirmar(String evento, String datos) {
        String usuario = usuario();
        String detalle = limpiar(datos);
        ejecutarTrasCommit(() -> log.info("evento={} usuario={} {}", evento, usuario, detalle));
    }

    public static void confirmarAdvertencia(String evento, String datos) {
        String usuario = usuario();
        String detalle = limpiar(datos);
        ejecutarTrasCommit(() -> log.warn("evento={} usuario={} {}", evento, usuario, detalle));
    }

    public static void rechazar(String operacion, Long sesionId, Long horarioId, String motivo) {
        log.warn("evento=OPERACION_RECHAZADA usuario={} operacion={} sesion={} horario={} motivo={}",
                usuario(), operacion, valorId(sesionId), valorId(horarioId), limpiar(motivo));
    }

    public static void error(String operacion, Long sesionId, Long horarioId, RuntimeException causa) {
        StackTraceElement[] traza = causa.getStackTrace();
        String origen = traza.length == 0 ? "-" : traza[0].toString();
        log.error("evento=ERROR_OPERACION usuario={} operacion={} sesion={} horario={} tipo={} origen={}",
                usuario(), operacion, valorId(sesionId), valorId(horarioId),
                causa.getClass().getSimpleName(), origen);
    }

    public static String usuarioActual() {
        String nombre = usuario();
        return nombre.length() <= 50 ? nombre : nombre.substring(0, 50);
    }

    private static void ejecutarTrasCommit(Runnable accion) {
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    accion.run();
                }
            });
        } else {
            accion.run();
        }
    }

    private static String usuario() {
        Authentication autenticacion = SecurityContextHolder.getContext().getAuthentication();
        if (autenticacion == null || autenticacion.getName() == null || autenticacion.getName().isBlank()) {
            return "sin_sesion";
        }
        return limpiar(autenticacion.getName());
    }

    private static Object valorId(Long id) {
        return id == null ? "-" : id;
    }

    private static String limpiar(String texto) {
        if (texto == null) {
            return "-";
        }
        String limpio = texto.replaceAll("[\\r\\n\\t]", "_").trim();
        return limpio.substring(0, Math.min(limpio.length(), 300));
    }
}