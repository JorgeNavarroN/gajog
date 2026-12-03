/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.utp.gajog.service;

import com.utp.gajog.dto.AsistenciaForm;
import com.utp.gajog.enums.EstadoAlumno;
import com.utp.gajog.enums.EstadoAsistencia;
import com.utp.gajog.enums.EstadoMatricula;
import com.utp.gajog.enums.EstadoMensualidad;
import com.utp.gajog.enums.EstadoSesionClase;
import com.utp.gajog.model.Alumno;
import com.utp.gajog.model.Asistencia;
import com.utp.gajog.model.Matricula;
import com.utp.gajog.model.Mensualidad;
import com.utp.gajog.model.SesionClase;
import com.utp.gajog.repository.AsistenciaConsultaRepository;
import com.utp.gajog.repository.AsistenciaRepository;
import com.utp.gajog.repository.MatriculaRepository;
import com.utp.gajog.repository.MensualidadRepository;
import com.utp.gajog.repository.SesionClaseRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 *
 * @author JOAQUIN
 */
@Service
public class AsistenciaService {

    private static final ZoneId ZONA = ZoneId.of("America/Lima");
    public static final String ESTADO_CUOTA_SIN_GENERAR = "SIN_CUOTA";

    private final SesionClaseRepository sesionClaseRepository;
    private final SesionClaseService sesionClaseService;
    private final MatriculaRepository matriculaRepository;
    private final AsistenciaRepository asistenciaRepository;
    private final AsistenciaConsultaRepository asistenciaConsultaRepository;
    private final MensualidadRepository mensualidadRepository;
    private final boolean exigirMensualidadPagada;

    @Autowired
    public AsistenciaService(
            SesionClaseRepository sesionClaseRepository,
            SesionClaseService sesionClaseService,
            MatriculaRepository matriculaRepository,
            AsistenciaRepository asistenciaRepository,
            AsistenciaConsultaRepository asistenciaConsultaRepository,
            MensualidadRepository mensualidadRepository,
            @Value("${gajog.asistencia.exigir-mensualidad-pagada:false}") boolean exigirMensualidadPagada) {

        this.sesionClaseRepository = sesionClaseRepository;
        this.sesionClaseService = sesionClaseService;
        this.matriculaRepository = matriculaRepository;
        this.asistenciaRepository = asistenciaRepository;
        this.asistenciaConsultaRepository = asistenciaConsultaRepository;
        this.mensualidadRepository = mensualidadRepository;
        this.exigirMensualidadPagada = exigirMensualidadPagada;
    }

    public boolean isExigirMensualidadPagada() {
        return exigirMensualidadPagada;
    }

    /**
     * Guarda la asistencia para una combinación (grupoId, claveSesion).
     * Si la sesión todavía no existe en BD, la crea de forma idempotente en la misma transacción.
     */
    @Transactional
    public ResultadoGuardado guardarPorClaseYFecha(
            Long grupoId, String claveSesion, AsistenciaForm formulario) {

        SesionClaseService.SeleccionClaseFecha seleccion = sesionClaseService
                .validarSeleccion(grupoId, claveSesion, true);

        SesionClase sesion = sesionClaseService.obtenerOCrearSesionParaGuardar(
                seleccion.horario().getId(), seleccion.fecha());

        return guardarEnSesion(sesion.getId(), formulario);
    }

    /** Guarda asistencia sobre una sesión ya creada (compatibilidad con /asistencias/sesiones/{id}). */
    @Transactional
    public ResultadoGuardado guardar(Long sesionId, AsistenciaForm formulario) {
        return guardarEnSesion(sesionId, formulario);
    }

    /**
     * Prepara la lista de alumnos habilitados para una clase y fecha SIN crear sesión en BD.
     * En una sola consulta en lote trae las mensualidades del mes/año de la clase (sin N+1).
     */
    @Transactional(readOnly = true)
    public AsistenciaForm prepararFormularioParaSeleccion(
            Long grupoId, LocalDate fecha, SesionClase sesionExistente) {

        if (sesionExistente != null && sesionExistente.getEstado() == EstadoSesionClase.CANCELADA) {
            throw new IllegalStateException(
                    "La sesión de clase está cancelada y no admite asistencia.");
        }

        Map<Long, Asistencia> existentes = cargarAsistenciasExistentes(
                sesionExistente != null ? sesionExistente.getId() : null);

        return construirFormulario(grupoId, fecha, existentes);
    }

    @Transactional(readOnly = true)
    public AsistenciaForm prepararFormulario(Long sesionId) {
        if (sesionId == null) {
            throw new IllegalArgumentException("Selecciona una sesión.");
        }

        SesionClase sesion = sesionClaseRepository.findById(sesionId)
                .orElseThrow(() -> new IllegalArgumentException("La sesión no existe."));

        sesionClaseService.exigirAccesoAGrupo(sesion.getHorario().getGrupo());

        return prepararFormularioParaSeleccion(
                sesion.getHorario().getGrupo().getId(),
                sesion.getFecha(),
                sesion);
    }

    private ResultadoGuardado guardarEnSesion(Long sesionId, AsistenciaForm formulario) {
        if (sesionId == null) {
            throw new IllegalArgumentException("Selecciona una sesión.");
        }

        SesionClase sesion = sesionClaseRepository
                .findByIdConBloqueo(sesionId)
                .orElseThrow(() -> new IllegalArgumentException("La sesión no existe."));

        sesionClaseService.exigirAccesoAGrupo(sesion.getHorario().getGrupo());
        sesionClaseService.exigirVentanaEdicion(sesion.getFecha());

        if (sesion.getEstado() == EstadoSesionClase.CANCELADA) {
            throw new IllegalStateException(
                    "No se puede registrar asistencia en una sesión cancelada.");
        }

        if (sesion.getFecha().isAfter(LocalDate.now(ZONA))) {
            throw new IllegalArgumentException(
                    "No se puede registrar asistencia de una fecha futura.");
        }

        if (formulario == null
                || formulario.getDetalles() == null
                || formulario.getDetalles().isEmpty()) {
            throw new IllegalArgumentException("La lista de asistencia está vacía.");
        }

        Map<Long, Asistencia> existentes = cargarAsistenciasExistentes(sesionId);
        Map<Long, Alumno> todosEnLista = resolverAlumnosPermitidos(
                sesion.getHorario().getGrupo().getId(),
                sesion.getFecha(),
                existentes);

        Map<Long, Mensualidad> mensualidadesPorAlumno = cargarMensualidadesEnLote(
                todosEnLista.keySet(), sesion.getFecha());

        // Si exigirMensualidadPagada está activo, excluye de la marcación a quienes adeudan
        // y no tienen asistencia histórica previa.
        Map<Long, Alumno> alumnosMarcables = new LinkedHashMap<>();
        for (Map.Entry<Long, Alumno> entrada : todosEnLista.entrySet()) {
            Long alumnoId = entrada.getKey();
            boolean bloqueado = estaBloqueadoPorDeuda(
                    mensualidadesPorAlumno.get(alumnoId),
                    existentes.containsKey(alumnoId));
            if (!bloqueado) {
                alumnosMarcables.put(alumnoId, entrada.getValue());
            }
        }

        if (alumnosMarcables.isEmpty()) {
            throw new IllegalStateException(
                    "No hay alumnos habilitados para registrar asistencia en esta sesión.");
        }

        Set<Long> alumnosRecibidos = new HashSet<>();

        // Validación completa antes de persistir cualquier cambio.
        for (AsistenciaForm.Detalle detalle : formulario.getDetalles()) {
            if (detalle == null
                    || detalle.getAlumnoId() == null
                    || detalle.getEstado() == null) {
                throw new IllegalArgumentException(
                        "Marca Presente o Ausente para cada alumno.");
            }

            Long alumnoId = detalle.getAlumnoId();
            if (!alumnosRecibidos.add(alumnoId)) {
                throw new IllegalArgumentException(
                        "La lista contiene alumnos duplicados.");
            }

            if (!alumnosMarcables.containsKey(alumnoId)) {
                throw new IllegalArgumentException(
                        "La lista contiene un alumno que no está habilitado para esta sesión.");
            }
        }

        if (!alumnosRecibidos.equals(alumnosMarcables.keySet())) {
            throw new IllegalArgumentException(
                    "La lista de alumnos cambió. Recarga la clase y completa la asistencia.");
        }

        LocalDateTime ahora = LocalDateTime.now(ZONA);
        int presentes = 0;
        int ausentes = 0;

        for (AsistenciaForm.Detalle detalle : formulario.getDetalles()) {
            Long alumnoId = detalle.getAlumnoId();
            Asistencia asistencia = existentes.get(alumnoId);

            if (asistencia == null) {
                asistencia = new Asistencia();
                asistencia.setSesion(sesion);
                asistencia.setAlumno(alumnosMarcables.get(alumnoId));
            }

            asistencia.setEstado(detalle.getEstado());
            asistencia.setFechaRegistro(ahora);
            asistenciaRepository.save(asistencia);

            if (detalle.getEstado() == EstadoAsistencia.ASISTIO) {
                presentes++;
            } else {
                ausentes++;
            }
        }

        // Coherencia de ciclo de vida: al registrar asistencia la sesión queda FINALIZADA.
        sesion.setEstado(EstadoSesionClase.FINALIZADA);
        sesionClaseRepository.save(sesion);

        AuditoriaAsistencia.confirmar("ASISTENCIA_GUARDADA",
                "sesion=" + sesion.getId()
                + " grupo=" + sesion.getHorario().getGrupo().getId()
                + " fecha=" + sesion.getFecha()
                + " presentes=" + presentes
                + " ausentes=" + ausentes);

        return new ResultadoGuardado(sesion.getId(), presentes, ausentes);
    }

    private AsistenciaForm construirFormulario(
            Long grupoId, LocalDate fecha, Map<Long, Asistencia> existentes) {

        Map<Long, Alumno> activosHabilitados = resolverActivosHabilitados(grupoId, fecha);
        Map<Long, Alumno> permitidos = combinarConExistentes(activosHabilitados, existentes);

        // Consulta en lote (1 query para toda la lista) del estado de la mensualidad del mes de la clase.
        Map<Long, Mensualidad> mensualidadesPorAlumno = cargarMensualidadesEnLote(
                permitidos.keySet(), fecha);

        AsistenciaForm formulario = new AsistenciaForm();
        for (Alumno alumno : permitidos.values()) {
            AsistenciaForm.Detalle detalle = new AsistenciaForm.Detalle();
            detalle.setAlumnoId(alumno.getId());
            detalle.setNombreAlumno(
                    alumno.getPersona().getApellidos()
                    + ", " + alumno.getPersona().getNombres());
            detalle.setDniAlumno(alumno.getPersona().getDni());
            detalle.setHistoricoRetirado(!activosHabilitados.containsKey(alumno.getId()));

            Asistencia existente = existentes.get(alumno.getId());
            if (existente != null) {
                detalle.setEstado(existente.getEstado());
            }

            Mensualidad cuota = mensualidadesPorAlumno.get(alumno.getId());
            if (cuota != null) {
                detalle.setMensualidadId(cuota.getId());
                detalle.setEstadoMensualidad(cuota.getEstado().name());
            } else {
                detalle.setEstadoMensualidad(ESTADO_CUOTA_SIN_GENERAR);
            }

            boolean bloqueado = estaBloqueadoPorDeuda(cuota, existente != null);
            detalle.setBloqueadoPorDeuda(bloqueado);
            if (bloqueado) {
                detalle.setMotivoBloqueo(construirMotivoBloqueo(cuota));
            }

            formulario.getDetalles().add(detalle);
        }

        formulario.getDetalles().sort(
                Comparator.comparing(AsistenciaForm.Detalle::getNombreAlumno));

        // Asigna índices consecutivos (0..k-1) solo a los alumnos marcables para evitar huecos en el POST.
        int indice = 0;
        for (AsistenciaForm.Detalle detalle : formulario.getDetalles()) {
            if (!detalle.isBloqueadoPorDeuda()) {
                detalle.setIndiceFormulario(indice++);
            }
        }

        return formulario;
    }

    private Map<Long, Mensualidad> cargarMensualidadesEnLote(Set<Long> alumnoIds, LocalDate fechaClase) {
        Map<Long, Mensualidad> mapa = new HashMap<>();
        if (alumnoIds == null || alumnoIds.isEmpty() || fechaClase == null) {
            return mapa;
        }
        List<Mensualidad> cuotas = mensualidadRepository.findByAlumno_IdInAndAnioAndMes(
                alumnoIds, fechaClase.getYear(), fechaClase.getMonthValue());
        for (Mensualidad cuota : cuotas) {
            if (cuota.getAlumno() != null && cuota.getAlumno().getId() != null) {
                mapa.putIfAbsent(cuota.getAlumno().getId(), cuota);
            }
        }
        return mapa;
    }

    private boolean estaBloqueadoPorDeuda(Mensualidad cuota, boolean yaTieneAsistencia) {
        if (!exigirMensualidadPagada || yaTieneAsistencia) {
            return false;
        }
        return cuota == null || cuota.getEstado() != EstadoMensualidad.PAGADA;
    }

    private static String construirMotivoBloqueo(Mensualidad cuota) {
        if (cuota == null) {
            return "Bloqueado: sin cuota generada para este mes.";
        }
        if (cuota.getEstado() == EstadoMensualidad.VENCIDA) {
            return "Bloqueado: mensualidad vencida.";
        }
        return "Bloqueado: mensualidad pendiente de pago.";
    }

    private Map<Long, Asistencia> cargarAsistenciasExistentes(Long sesionId) {
        Map<Long, Asistencia> mapa = new HashMap<>();
        if (sesionId == null) {
            return mapa;
        }
        for (Asistencia asistencia : asistenciaConsultaRepository.findConAlumnoPorSesion(sesionId)) {
            if (asistencia.getAlumno() != null && asistencia.getAlumno().getId() != null) {
                mapa.put(asistencia.getAlumno().getId(), asistencia);
            }
        }
        return mapa;
    }

    private Map<Long, Alumno> resolverAlumnosPermitidos(
            Long grupoId, LocalDate fecha, Map<Long, Asistencia> existentes) {
        Map<Long, Alumno> activos = resolverActivosHabilitados(grupoId, fecha);
        return combinarConExistentes(activos, existentes);
    }

    /**
     * Alumnos habilitados actuales: matrícula ACTIVA en el grupo, alumno ACTIVO
     * y fechaMatricula <= fecha de la clase.
     */
    private Map<Long, Alumno> resolverActivosHabilitados(Long grupoId, LocalDate fecha) {
        List<Matricula> matriculas = matriculaRepository
                .findByGrupo_IdAndEstado(grupoId, EstadoMatricula.ACTIVA);

        Map<Long, Alumno> habilitados = new LinkedHashMap<>();
        for (Matricula matricula : matriculas) {
            if (matricula.getFechaMatricula() == null
                    || matricula.getFechaMatricula().isAfter(fecha)) {
                continue;
            }
            Alumno alumno = matricula.getAlumno();
            if (alumno == null || alumno.getEstado() != EstadoAlumno.ACTIVO) {
                continue;
            }
            habilitados.putIfAbsent(alumno.getId(), alumno);
        }
        return habilitados;
    }

    /**
     * Unión con alumnos que ya tenían asistencia registrada en la sesión (corrige H12:
     * si un alumno se retira después de la clase, sigue visible y editable en el histórico).
     */
    private Map<Long, Alumno> combinarConExistentes(
            Map<Long, Alumno> activosHabilitados,
            Map<Long, Asistencia> existentes) {
        Map<Long, Alumno> combinados = new LinkedHashMap<>(activosHabilitados);
        for (Asistencia asistencia : existentes.values()) {
            Alumno alumno = asistencia.getAlumno();
            if (alumno != null && alumno.getId() != null) {
                combinados.putIfAbsent(alumno.getId(), alumno);
            }
        }
        return combinados;
    }

    public record ResultadoGuardado(Long sesionId, int presentes, int ausentes) {
    }
}