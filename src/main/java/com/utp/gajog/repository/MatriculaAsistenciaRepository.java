package com.utp.gajog.repository;

import com.utp.gajog.enums.EstadoAlumno;
import com.utp.gajog.enums.EstadoMatricula;
import com.utp.gajog.model.Alumno;
import com.utp.gajog.model.Matricula;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Consultas de matrícula propias de los módulos Mensualidades y Asistencia.
 * Se mantiene separada de MatriculaRepository para no alterar contratos usados por otros módulos.
 */
public interface MatriculaAsistenciaRepository extends JpaRepository<Matricula, Long> {

    /**
     * Devuelve los alumnos en estado dado que poseen al menos una matrícula en el estado indicado.
     * Usado en la generación mensual de cuotas.
     */
    @Query("""
        SELECT DISTINCT m.alumno
        FROM Matricula m
        WHERE m.estado = :estadoMatricula
          AND m.alumno.estado = :estadoAlumno
        """)
    List<Alumno> findAlumnosActivosConMatriculaActiva(
            @Param("estadoMatricula") EstadoMatricula estadoMatricula,
            @Param("estadoAlumno") EstadoAlumno estadoAlumno);
}