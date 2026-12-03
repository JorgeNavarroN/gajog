package com.utp.gajog.repository;

import com.utp.gajog.model.Asistencia;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Consultas de lectura y lote de asistencias propias del módulo de Asistencia.
 * Se separa de AsistenciaRepository para no alterar contratos usados por otros módulos.
 */
public interface AsistenciaConsultaRepository extends JpaRepository<Asistencia, Long> {

    /** Carga las asistencias de una sesión con alumno y persona en una sola consulta. */
    @EntityGraph(attributePaths = {"alumno.persona"})
    @Query("SELECT a FROM Asistencia a WHERE a.sesion.id = :sesionId")
    List<Asistencia> findConAlumnoPorSesion(@Param("sesionId") Long sesionId);

    /** Devuelve los IDs de sesiones que ya tienen al menos un registro de asistencia (consulta en lote). */
    @Query("SELECT DISTINCT a.sesion.id FROM Asistencia a WHERE a.sesion.id IN :sesionIds")
    List<Long> findSesionIdsConAsistencia(@Param("sesionIds") Collection<Long> sesionIds);
}