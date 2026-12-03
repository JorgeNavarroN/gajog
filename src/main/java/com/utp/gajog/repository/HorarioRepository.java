package com.utp.gajog.repository;

import com.utp.gajog.enums.DiaSemana;
import com.utp.gajog.model.Horario;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HorarioRepository extends JpaRepository<Horario, Long> {

    List<Horario> findByGrupo_Id(Long grupoId);

    @Query(
            value = "SELECT * FROM horarios WHERE id = :id FOR UPDATE",
            nativeQuery = true)
    Optional<Horario> findByIdConBloqueo(@Param("id") Long id);

    @EntityGraph(attributePaths = {"grupo.categoria"})
    List<Horario> findByGrupo_ActivoTrueOrderByGrupo_NombreAscDiaSemanaAscHoraInicioAsc();

    // Conservado por compatibilidad con las llamadas de main.
    @Query("""
        SELECT COUNT(h)
        FROM Horario h
        WHERE h.grupo.activo = true
          AND h.grupo.instructor.id = :instructorId
          AND h.diaSemana = :dia
          AND h.horaInicio < :fin
          AND h.horaFin > :inicio
        """)
    long contarCrucesInstructor(
            @Param("instructorId") Long instructorId,
            @Param("dia") DiaSemana dia,
            @Param("inicio") LocalTime inicio,
            @Param("fin") LocalTime fin);

    @Query("""
        SELECT COUNT(h)
        FROM Horario h
        WHERE h.grupo.activo = true
          AND h.grupo.instructor.id = :instructorId
          AND h.diaSemana = :dia
          AND h.horaInicio < :horaFin
          AND h.horaFin > :horaInicio
          AND (
              h.grupo.fechaInicio IS NULL
              OR h.grupo.fechaInicio <= :fechaFin
          )
          AND (
              h.grupo.fechaFin IS NULL
              OR h.grupo.fechaFin >= :fechaInicio
          )
        """)
    long contarCrucesInstructorEnPeriodo(
            @Param("instructorId") Long instructorId,
            @Param("dia") DiaSemana dia,
            @Param("horaInicio") LocalTime horaInicio,
            @Param("horaFin") LocalTime horaFin,
            @Param("fechaInicio") LocalDate fechaInicio,
            @Param("fechaFin") LocalDate fechaFin);

    @Query("""
        SELECT COUNT(h)
        FROM Horario h
        WHERE h.grupo.activo = true
          AND h.aula.id = :aulaId
          AND h.diaSemana = :dia
          AND h.horaInicio < :horaFin
          AND h.horaFin > :horaInicio
          AND (
              h.grupo.fechaInicio IS NULL
              OR h.grupo.fechaInicio <= :fechaFin
          )
          AND (
              h.grupo.fechaFin IS NULL
              OR h.grupo.fechaFin >= :fechaInicio
          )
        """)
    long contarCrucesAulaEnPeriodo(
            @Param("aulaId") Long aulaId,
            @Param("dia") DiaSemana dia,
            @Param("horaInicio") LocalTime horaInicio,
            @Param("horaFin") LocalTime horaFin,
            @Param("fechaInicio") LocalDate fechaInicio,
            @Param("fechaFin") LocalDate fechaFin);

    // Consultas del módulo de Asistencia.
    @EntityGraph(attributePaths = {
        "grupo.categoria",
        "grupo.instructor.persona"
    })
    @Query("""
        SELECT h
        FROM Horario h
        WHERE h.grupo.activo = true
        ORDER BY h.grupo.nombre ASC, h.diaSemana ASC, h.horaInicio ASC
        """)
    List<Horario> findActivosConDetalle();

    @EntityGraph(attributePaths = {
        "grupo.categoria",
        "grupo.instructor.persona"
    })
    @Query("""
        SELECT h
        FROM Horario h
        WHERE h.grupo.activo = true
          AND h.grupo.id = :grupoId
        ORDER BY h.diaSemana ASC, h.horaInicio ASC
        """)
    List<Horario> findActivosPorGrupoConDetalle(
            @Param("grupoId") Long grupoId);
}