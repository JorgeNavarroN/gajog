package com.utp.gajog.repository;

import com.utp.gajog.enums.EstadoAlumno;
import com.utp.gajog.model.Alumno;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 *
 * @author JORGE
 */
public interface AlumnoRepository extends JpaRepository<Alumno, Long> {

    Optional<Alumno> findByPersona_Dni(String dni);

    List<Alumno> findByEstado(EstadoAlumno estado);

    @Query(value = "SELECT * FROM alumnos WHERE id = :id FOR UPDATE", nativeQuery = true)
    Optional<Alumno> findByIdConBloqueo(@Param("id") Long id);

}
