package com.utp.gajog.repository;

import com.utp.gajog.model.Instructor;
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
public interface InstructorRepository extends JpaRepository<Instructor, Long> {

    @EntityGraph(attributePaths = {"persona"})
    List<Instructor> findAllByOrderByPersona_ApellidosAsc();

    @Query(
            value = "SELECT * FROM instructores WHERE id = :id FOR UPDATE",
            nativeQuery = true
    )
    Optional<Instructor> findByIdConBloqueo(@Param("id") Long id);
}
