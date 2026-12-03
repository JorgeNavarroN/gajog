/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Interface.java to edit this template
 */
package com.utp.gajog.repository;

import com.utp.gajog.enums.EstadoMensualidad;
import com.utp.gajog.model.Mensualidad;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 *
 * @author JORGE
 */
public interface MensualidadRepository extends JpaRepository<Mensualidad, Long> {

    Optional<Mensualidad> findByAlumno_IdAndAnioAndMes(
            Long alumnoId, Integer anio, Integer mes);

    List<Mensualidad> findByAlumno_IdOrderByAnioDescMesDesc(
            Long alumnoId);

    List<Mensualidad> findByEstadoAndFechaVencimientoBefore(
            EstadoMensualidad estado, LocalDate fecha);

    @EntityGraph(attributePaths = {"alumno.persona"})
    List<Mensualidad> findByAnioAndMesOrderByAlumno_Persona_ApellidosAsc(
            Integer anio, Integer mes);

    @Query(
            value = "SELECT * FROM mensualidades WHERE id = :id FOR UPDATE",
            nativeQuery = true
    )
    Optional<Mensualidad> findByIdConBloqueo(@Param("id") Long id);

    // --- Consultas agregadas para los módulos de Mensualidades y Asistencia ---

    /** Años distintos con mensualidades registradas, del más reciente al más antiguo. */
    @Query("SELECT DISTINCT m.anio FROM Mensualidad m ORDER BY m.anio DESC")
    List<Integer> findAniosDisponibles();

    /** IDs de alumnos que ya tienen cuota en un período (para generación idempotente). */
    @Query("SELECT m.alumno.id FROM Mensualidad m WHERE m.anio = :anio AND m.mes = :mes")
    List<Long> findAlumnoIdsPorPeriodo(
            @Param("anio") Integer anio,
            @Param("mes") Integer mes);

    /** Consulta en lote de mensualidades por lista de alumnos para la pantalla de Asistencia (evita N+1). */
    List<Mensualidad> findByAlumno_IdInAndAnioAndMes(
            Collection<Long> alumnoIds, Integer anio, Integer mes);

    /** Carga paginada de cuotas pendientes/vencidas con filtro opcional de mes (0 = todos) y búsqueda q. */
    @EntityGraph(attributePaths = {"alumno.persona"})
    @Query("""
        SELECT m
        FROM Mensualidad m
        JOIN m.alumno a
        JOIN a.persona p
        WHERE m.anio = :anio
          AND (:mes = 0 OR m.mes = :mes)
          AND m.estado IN :estados
          AND (
              :q = ''
              OR LOWER(CONCAT(p.apellidos, CONCAT(' ', p.nombres))) LIKE LOWER(CONCAT('%', CONCAT(:q, '%')))
              OR LOWER(CONCAT(p.nombres, CONCAT(' ', p.apellidos))) LIKE LOWER(CONCAT('%', CONCAT(:q, '%')))
              OR p.dni LIKE CONCAT('%', CONCAT(:q, '%'))
          )
        ORDER BY CASE WHEN m.estado = com.utp.gajog.enums.EstadoMensualidad.VENCIDA THEN 0 ELSE 1 END,
                 m.fechaVencimiento ASC,
                 p.apellidos ASC,
                 p.nombres ASC
        """)
    Page<Mensualidad> buscarPendientesPaginado(
            @Param("anio") Integer anio,
            @Param("mes") Integer mes,
            @Param("estados") Collection<EstadoMensualidad> estados,
            @Param("q") String q,
            Pageable pageable);

    /** Carga las cuotas pendientes del período para poblar el selector del modal de cobro. */
    @EntityGraph(attributePaths = {"alumno.persona"})
    @Query("""
        SELECT m
        FROM Mensualidad m
        JOIN m.alumno a
        JOIN a.persona p
        WHERE m.anio = :anio
          AND (:mes = 0 OR m.mes = :mes)
          AND m.estado IN :estados
        ORDER BY m.mes ASC, p.apellidos ASC, p.nombres ASC
        """)
    List<Mensualidad> buscarPendientesParaSelector(
            @Param("anio") Integer anio,
            @Param("mes") Integer mes,
            @Param("estados") Collection<EstadoMensualidad> estados);

    @Query("""
        SELECT COUNT(m)
        FROM Mensualidad m
        WHERE m.anio = :anio
          AND (:mes = 0 OR m.mes = :mes)
          AND m.estado = :estado
        """)
    long contarPorPeriodoYEstado(
            @Param("anio") Integer anio,
            @Param("mes") Integer mes,
            @Param("estado") EstadoMensualidad estado);

    @Query("""
        SELECT COUNT(m)
        FROM Mensualidad m
        WHERE m.anio = :anio
          AND (:mes = 0 OR m.mes = :mes)
          AND m.estado IN :estados
        """)
    long contarPorPeriodoYEstados(
            @Param("anio") Integer anio,
            @Param("mes") Integer mes,
            @Param("estados") Collection<EstadoMensualidad> estados);

    @Query("""
        SELECT COALESCE(SUM(m.monto), 0)
        FROM Mensualidad m
        WHERE m.anio = :anio
          AND (:mes = 0 OR m.mes = :mes)
          AND m.estado = :estado
        """)
    BigDecimal sumarMontoPorPeriodoYEstado(
            @Param("anio") Integer anio,
            @Param("mes") Integer mes,
            @Param("estado") EstadoMensualidad estado);

    @Query("""
        SELECT COALESCE(SUM(m.monto), 0)
        FROM Mensualidad m
        WHERE m.anio = :anio
          AND (:mes = 0 OR m.mes = :mes)
          AND m.estado IN :estados
        """)
    BigDecimal sumarMontoPorPeriodoYEstados(
            @Param("anio") Integer anio,
            @Param("mes") Integer mes,
            @Param("estados") Collection<EstadoMensualidad> estados);
}