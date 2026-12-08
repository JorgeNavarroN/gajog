-- =====================================================================
-- GAJOG TKD - Migración aditiva para módulos Mensualidades y Asistencia
--
-- Necesaria en producción (application-prod.properties usa ddl-auto=none).
-- Solo agrega columnas NULLABLE; no modifica ni elimina datos existentes.
-- Recomendación: ejecutar respaldo previo (scripts/windows/respaldo-bd.ps1).
-- =====================================================================

-- 1. Trazabilidad de anulación de pagos de mensualidad
ALTER TABLE pagos
    ADD COLUMN motivo_anulacion VARCHAR(200) NULL,
    ADD COLUMN fecha_anulacion DATETIME NULL,
    ADD COLUMN anulado_por VARCHAR(50) NULL;

-- 2. Trazabilidad de cancelación de sesiones de clase
ALTER TABLE sesiones_clase
    ADD COLUMN motivo_cancelacion VARCHAR(200) NULL,
    ADD COLUMN fecha_cancelacion DATETIME NULL,
    ADD COLUMN cancelado_por VARCHAR(50) NULL;