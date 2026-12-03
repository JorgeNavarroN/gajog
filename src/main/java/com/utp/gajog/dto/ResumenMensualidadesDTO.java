package com.utp.gajog.dto;

import java.math.BigDecimal;

/**
 * Totales del período seleccionado para las tarjetas de resumen de Mensualidades.
 */
public record ResumenMensualidadesDTO(
        long pagadas,
        long pendientes,
        long vencidas,
        BigDecimal totalCobrado,
        BigDecimal totalPorCobrar) {

    public static ResumenMensualidadesDTO vacio() {
        return new ResumenMensualidadesDTO(0, 0, 0, BigDecimal.ZERO, BigDecimal.ZERO);
    }
}