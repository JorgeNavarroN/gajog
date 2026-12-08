package com.utp.gajog.dto;

import java.util.List;

/**
 *
 * @author JORGE
 */
public record GrupoListadoDTO(
        Long id,
        String nombre,
        String categoria,
        String instructor,
        int cupoMaximo,
        long ocupados,
        long vacantes,
        boolean activo,
        List<String> horarios) {

}
