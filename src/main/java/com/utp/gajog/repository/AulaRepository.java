/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Interface.java to edit this template
 */
package com.utp.gajog.repository;

import com.utp.gajog.model.Aula;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 *
 * @author JORGE
 */
public interface AulaRepository extends JpaRepository<Aula, Long> {

    List<Aula> findByActivoTrueOrderByNombreAsc();

    @Query(
            value = "SELECT * FROM aulas WHERE id = :id FOR UPDATE",
            nativeQuery = true)
    Optional<Aula> findByIdConBloqueo(@Param("id") Long id);
}
