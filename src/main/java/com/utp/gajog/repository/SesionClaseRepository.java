/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Interface.java to edit this template
 */
package com.utp.gajog.repository;

import com.utp.gajog.model.SesionClase;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 *
 * @author JORGE
 */
public interface SesionClaseRepository extends JpaRepository<SesionClase, Long> {

    List<SesionClase> findByFecha(LocalDate fecha);

    List<SesionClase> findByHorario_IdAndFecha(
            Long horarioId, LocalDate fecha);

    List<SesionClase> findByHorario_Grupo_IdAndFechaOrderByHoraInicioAsc(
            Long grupoId,
            LocalDate fecha);

    @Query(
            value = "SELECT * FROM sesiones_clase WHERE id = :id FOR UPDATE",
            nativeQuery = true
    )
    Optional<SesionClase> findByIdConBloqueo(@Param("id") Long id);

    @EntityGraph(attributePaths = {
        "horario.grupo.categoria",
        "instructor.persona"
    })
    @Query("SELECT s FROM SesionClase s WHERE s.id = :id")
    Optional<SesionClase> buscarParaPantalla(@Param("id") Long id);

    // --- Consultas agregadas para el módulo de Asistencia ---

    /** Carga en lote las sesiones del grupo dentro de una ventana de fechas (sin N+1). */
    @EntityGraph(attributePaths = {"horario"})
    List<SesionClase> findByHorario_Grupo_IdAndFechaBetween(
            Long grupoId, LocalDate desde, LocalDate hasta);
}