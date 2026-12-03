package com.utp.gajog.dto;

/**
 * Formulario de confirmación para anular un pago de mensualidad.
 */
public class AnularPagoForm {

    private String motivo;

    public String getMotivo() {
        return motivo;
    }

    public void setMotivo(String motivo) {
        this.motivo = motivo;
    }
}