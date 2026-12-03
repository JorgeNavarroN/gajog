package com.utp.gajog.repository;

import com.utp.gajog.enums.EstadoPago;
import com.utp.gajog.enums.TipoPago;
import com.utp.gajog.model.Pago;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Consultas específicas de pagos para el módulo de Mensualidades.
 * Se separa de PagoRepository para no alterar contratos usados por otros módulos.
 */
public interface PagoMensualidadRepository extends JpaRepository<Pago, Long> {

    List<Pago> findByMensualidad_IdAndEstado(
            Long mensualidadId, EstadoPago estado);

    /** Verifica si existe algún pago asociado (registrado o anulado) para proteger el historial. */
    boolean existsByMensualidad_Id(Long mensualidadId);

    @EntityGraph(attributePaths = {
        "alumno.persona",
        "mensualidad"
    })
    List<Pago> findByMensualidad_AnioAndMensualidad_MesAndTipoPagoAndEstadoOrderByFechaPagoDesc(
            Integer anio,
            Integer mes,
            TipoPago tipoPago,
            EstadoPago estado);

    /** Búsqueda paginada de pagos de mensualidad filtrando por año, mes (0 = todos), estado y texto q. */
    @EntityGraph(attributePaths = {
        "alumno.persona",
        "mensualidad"
    })
    @Query("""
        SELECT p
        FROM Pago p
        JOIN p.mensualidad m
        JOIN p.alumno a
        JOIN a.persona per
        WHERE p.tipoPago = :tipoPago
          AND p.estado = :estado
          AND m.anio = :anio
          AND (:mes = 0 OR m.mes = :mes)
          AND (
              :q = ''
              OR LOWER(CONCAT(per.apellidos, CONCAT(' ', per.nombres))) LIKE LOWER(CONCAT('%', CONCAT(:q, '%')))
              OR LOWER(CONCAT(per.nombres, CONCAT(' ', per.apellidos))) LIKE LOWER(CONCAT('%', CONCAT(:q, '%')))
              OR per.dni LIKE CONCAT('%', CONCAT(:q, '%'))
          )
        ORDER BY p.fechaPago DESC, p.id DESC
        """)
    Page<Pago> buscarPagosPaginado(
            @Param("anio") Integer anio,
            @Param("mes") Integer mes,
            @Param("tipoPago") TipoPago tipoPago,
            @Param("estado") EstadoPago estado,
            @Param("q") String q,
            Pageable pageable);

    @Query(
            value = "SELECT * FROM pagos WHERE id = :id FOR UPDATE",
            nativeQuery = true
    )
    Optional<Pago> findByIdConBloqueo(@Param("id") Long id);
}