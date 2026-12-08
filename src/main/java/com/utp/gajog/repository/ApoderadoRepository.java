package com.utp.gajog.repository;


import com.utp.gajog.model.Apoderado;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 *
 * @author JORGE
 */
public interface ApoderadoRepository extends JpaRepository<Apoderado, Long> {

    Optional<Apoderado> findByPersona_Dni(String dni);
}
