package com.utp.gajog.dto;

import java.time.LocalTime;
import java.util.List;

/**
 *
 * @author JORGE
 */
public record GrupoDisponibleDTO(Long id,
        String nombre,
        long vacantes,
        List<HorarioDTO> horarios) {

    public record HorarioDTO(
            String dia,
            LocalTime inicio,
            LocalTime fin
            ) {

    }
}
