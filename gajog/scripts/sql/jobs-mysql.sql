-- =====================================================================
-- GAJOG TKD - JOBS EN LA BASE DE DATOS (MySQL / MariaDB Event Scheduler)
--
-- Como se vio en clase: "es recomendable que los Jobs ejecuten
-- procedimientos almacenados". Este script crea:
--   1. La tabla auditoria_jobs (registro de cada ejecución)
--   2. El procedimiento sp_marcar_mensualidades_vencidas()
--   3. El procedimiento sp_limpiar_auditoria_jobs()
--   4. El evento ev_mensualidades_vencidas  (todos los días 00:30)
--   5. El evento ev_limpieza_auditoria       (todos los domingos)
--   6. El evento ev_prueba_cada_minuto       (para la demostración en clase)
--
-- Ejecutar en MySQL Workbench / phpMyAdmin sobre la base taekwondo_db,
-- o desde la consola:  mysql -u root taekwondo_db < scripts/sql/jobs-mysql.sql
-- =====================================================================

-- 0. Activar el programador de eventos de MySQL
SET GLOBAL event_scheduler = ON;

-- 1. Tabla donde cada job deja constancia de lo que hizo
CREATE TABLE IF NOT EXISTS auditoria_jobs (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    job         VARCHAR(60)  NOT NULL,
    filas       INT          NOT NULL DEFAULT 0,
    detalle     VARCHAR(255) NULL,
    ejecutado   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
);

DELIMITER $$

-- 2. Procedimiento: pasa a VENCIDA cada mensualidad PENDIENTE cuya fecha ya pasó
DROP PROCEDURE IF EXISTS sp_marcar_mensualidades_vencidas $$
CREATE PROCEDURE sp_marcar_mensualidades_vencidas()
BEGIN
    UPDATE mensualidades
       SET estado = 'VENCIDA'
     WHERE estado = 'PENDIENTE'
       AND fecha_vencimiento < CURDATE();

    INSERT INTO auditoria_jobs (job, filas, detalle)
    VALUES ('mensualidades_vencidas', ROW_COUNT(), 'PENDIENTE -> VENCIDA');
END $$

-- 3. Procedimiento: borra registros de auditoría con más de 30 días
DROP PROCEDURE IF EXISTS sp_limpiar_auditoria_jobs $$
CREATE PROCEDURE sp_limpiar_auditoria_jobs()
BEGIN
    DELETE FROM auditoria_jobs WHERE ejecutado < NOW() - INTERVAL 30 DAY;
    INSERT INTO auditoria_jobs (job, filas, detalle)
    VALUES ('limpieza_auditoria', ROW_COUNT(), 'registros de más de 30 días');
END $$

DELIMITER ;

-- 4. Job diario: mensualidades vencidas todos los días a las 00:30
DROP EVENT IF EXISTS ev_mensualidades_vencidas;
CREATE EVENT ev_mensualidades_vencidas
    ON SCHEDULE EVERY 1 DAY
    STARTS (TIMESTAMP(CURDATE()) + INTERVAL 1 DAY + INTERVAL 30 MINUTE)
    COMMENT 'GAJOG: marca mensualidades vencidas'
    DO CALL sp_marcar_mensualidades_vencidas();

-- 5. Job semanal: limpieza de la auditoría
DROP EVENT IF EXISTS ev_limpieza_auditoria;
CREATE EVENT ev_limpieza_auditoria
    ON SCHEDULE EVERY 1 WEEK
    STARTS (TIMESTAMP(CURDATE()) + INTERVAL 1 DAY + INTERVAL 3 HOUR)
    COMMENT 'GAJOG: limpieza semanal de auditoria_jobs'
    DO CALL sp_limpiar_auditoria_jobs();

-- 6. Job de demostración: cada minuto deja una fila (como el ejemplo de clase)
DROP EVENT IF EXISTS ev_prueba_cada_minuto;
CREATE EVENT ev_prueba_cada_minuto
    ON SCHEDULE EVERY 1 MINUTE
    COMMENT 'GAJOG: demostracion del Event Scheduler'
    DO INSERT INTO auditoria_jobs (job, detalle) VALUES ('prueba_cada_minuto', 'el event scheduler funciona');

-- ---------------------------------------------------------------------
-- Comprobar:
--   SHOW EVENTS;
--   SELECT * FROM auditoria_jobs ORDER BY id DESC LIMIT 10;
--   CALL sp_marcar_mensualidades_vencidas();   -- ejecutar a mano
-- Detener la demostración:
--   DROP EVENT ev_prueba_cada_minuto;
-- ---------------------------------------------------------------------
