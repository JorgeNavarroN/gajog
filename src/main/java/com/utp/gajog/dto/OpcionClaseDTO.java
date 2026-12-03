package com.utp.gajog.dto;

/**
 * Opción del desplegable "Clase": representa un grupo activo con horarios.
 */
public record OpcionClaseDTO(
        Long grupoId,
        String nombreGrupo,
        String categoria,
        Long instructorId,
        String nombreInstructor,
        String etiqueta) {
}