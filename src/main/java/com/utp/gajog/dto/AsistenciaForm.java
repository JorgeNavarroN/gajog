/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.utp.gajog.dto;

import com.utp.gajog.enums.EstadoAsistencia;
import java.util.ArrayList;
import java.util.List;

/**
 *
 * @author JOAQUIN
 */
public class AsistenciaForm {

    private List<Detalle> detalles = new ArrayList<>();

    public List<Detalle> getDetalles() {
        return detalles;
    }

    public void setDetalles(List<Detalle> detalles) {
        this.detalles = detalles;
    }

    public static class Detalle {

        private Long alumnoId;
        private EstadoAsistencia estado;
        private String nombreAlumno;
        private String dniAlumno;
        private boolean historicoRetirado;

        // Campos solo de visualización en pantalla (excluidos de setAllowedFields).
        private Long mensualidadId;
        private String estadoMensualidad;
        private boolean bloqueadoPorDeuda;
        private String motivoBloqueo;
        private Integer indiceFormulario;

        public Long getAlumnoId() {
            return alumnoId;
        }

        public void setAlumnoId(Long alumnoId) {
            this.alumnoId = alumnoId;
        }

        public EstadoAsistencia getEstado() {
            return estado;
        }

        public void setEstado(EstadoAsistencia estado) {
            this.estado = estado;
        }

        public String getNombreAlumno() {
            return nombreAlumno;
        }

        public void setNombreAlumno(String nombreAlumno) {
            this.nombreAlumno = nombreAlumno;
        }

        public String getDniAlumno() {
            return dniAlumno;
        }

        public void setDniAlumno(String dniAlumno) {
            this.dniAlumno = dniAlumno;
        }

        public boolean isHistoricoRetirado() {
            return historicoRetirado;
        }

        public void setHistoricoRetirado(boolean historicoRetirado) {
            this.historicoRetirado = historicoRetirado;
        }

        public Long getMensualidadId() {
            return mensualidadId;
        }

        public void setMensualidadId(Long mensualidadId) {
            this.mensualidadId = mensualidadId;
        }

        public String getEstadoMensualidad() {
            return estadoMensualidad;
        }

        public void setEstadoMensualidad(String estadoMensualidad) {
            this.estadoMensualidad = estadoMensualidad;
        }

        public boolean isBloqueadoPorDeuda() {
            return bloqueadoPorDeuda;
        }

        public void setBloqueadoPorDeuda(boolean bloqueadoPorDeuda) {
            this.bloqueadoPorDeuda = bloqueadoPorDeuda;
        }

        public String getMotivoBloqueo() {
            return motivoBloqueo;
        }

        public void setMotivoBloqueo(String motivoBloqueo) {
            this.motivoBloqueo = motivoBloqueo;
        }

        public Integer getIndiceFormulario() {
            return indiceFormulario;
        }

        public void setIndiceFormulario(Integer indiceFormulario) {
            this.indiceFormulario = indiceFormulario;
        }
    }
}