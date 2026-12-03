package com.utp.gajog.dto;

import com.utp.gajog.enums.EstadoSesionClase;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Opción del desplegable "Fecha": combina horarioId + fecha de forma inequívoca.
 */
public record OpcionFechaSesionDTO(
        String clave,
        Long horarioId,
        LocalDate fecha,
        LocalTime horaInicio,
        LocalTime horaFin,
        Long sesionId,
        EstadoSesionClase estadoSesion,
        boolean tieneAsistencia,
        boolean cancelada,
        String etiqueta) {
}