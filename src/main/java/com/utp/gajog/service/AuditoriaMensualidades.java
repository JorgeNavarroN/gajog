package com.utp.gajog.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Auditoría estructurada del módulo de Mensualidades (logger "MENSUALIDADES").
 * Sigue el patrón de AuditoriaExamenes: registra operaciones de escritura
 * únicamente después de confirmar la transacción (afterCommit) y sin datos sensibles.
 */
public final class AuditoriaMensualidades {

    private static final Logger log = LoggerFactory.getLogger("MENSUALIDADES");

    private AuditoriaMensualidades() {
    }

    /** Registra un evento normal (INFO) al confirmarse la transacción. */
    public static void confirmar(String evento, String datos) {
        String usuario = usuario();
        String detalle = limpiar(datos);
        ejecutarTrasCommit(() -> log.info("evento={} usuario={} {}", evento, usuario, detalle));
    }

    /** Registra un evento sensible de negocio (WARN: anulación o eliminación) al confirmarse la transacción. */
    public static void confirmarAdvertencia(String evento, String datos) {
        String usuario = usuario();
        String detalle = limpiar(datos);
        ejecutarTrasCommit(() -> log.warn("evento={} usuario={} {}", evento, usuario, detalle));
    }

    /** Registra un intento rechazado por validación o permiso (WARN). */
    public static void rechazar(String operacion, Long mensualidadId, Long pagoId, String motivo) {
        log.warn("evento=OPERACION_RECHAZADA usuario={} operacion={} mensualidad={} pago={} motivo={}",
                usuario(), operacion, valorId(mensualidadId), valorId(pagoId), limpiar(motivo));
    }

    /** Registra un fallo inesperado (ERROR) sin exponer datos internos del mensaje. */
    public static void error(String operacion, Long mensualidadId, Long pagoId, RuntimeException causa) {
        StackTraceElement[] traza = causa.getStackTrace();
        String origen = traza.length == 0 ? "-" : traza[0].toString();
        log.error("evento=ERROR_OPERACION usuario={} operacion={} mensualidad={} pago={} tipo={} origen={}",
                usuario(), operacion, valorId(mensualidadId), valorId(pagoId),
                causa.getClass().getSimpleName(), origen);
    }

    /** Devuelve el nombre del usuario autenticado (acotado para columnas VARCHAR(50)). */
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