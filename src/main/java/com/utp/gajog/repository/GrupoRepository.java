package com.utp.gajog.repository;

import com.utp.gajog.model.Grupo;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;

/**
 *
 * @author JORGE
 */
public interface GrupoRepository extends JpaRepository<Grupo, Long> {

    List<Grupo> findByCategoria_IdAndActivoTrue(Long categoriaId);

    @Query(
            value = "SELECT * FROM grupos WHERE id = :id FOR UPDATE",
            nativeQuery = true
    )
    Optional<Grupo> findByIdConBloqueo(@Param("id") Long id);

    @EntityGraph(attributePaths = {
        "categoria",
        "instructor.persona",
        "horarios"
    })
    @Query("SELECT DISTINCT g FROM Grupo g ORDER BY g.nombre")
    List<Grupo> listarParaGestion();

    boolean existsByNombreIgnoreCase(String nombre);
}
