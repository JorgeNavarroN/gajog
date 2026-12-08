package com.utp.gajog.repository;

import com.utp.gajog.enums.EstadoAlumno;
import com.utp.gajog.model.Alumno;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 *
 * @author JORGE
 */
public interface AlumnoRepository extends JpaRepository<Alumno, Long> {

    Optional<Alumno> findByPersona_Dni(String dni);

    List<Alumno> findByEstado(EstadoAlumno estado);

}
