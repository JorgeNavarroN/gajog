package com.utp.gajog.dto;

/**
 * Formulario de confirmación para cancelar una sesión de clase (feriado o imprevisto).
 */
public class CancelarSesionForm {

    private String motivo;

    public String getMotivo() {
        return motivo;
    }

    public void setMotivo(String motivo) {
        this.motivo = motivo;
    }
}