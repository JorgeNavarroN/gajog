/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.utp.gajog.service;

import com.utp.gajog.dto.OpcionClaseDTO;
import com.utp.gajog.dto.OpcionFechaSesionDTO;
import com.utp.gajog.dto.SesionClaseForm;
import com.utp.gajog.enums.DiaSemana;
import com.utp.gajog.enums.EstadoSesionClase;
import com.utp.gajog.model.Grupo;
import com.utp.gajog.model.Horario;
import com.utp.gajog.model.Instructor;
import com.utp.gajog.model.SesionClase;
import com.utp.gajog.model.Usuario;
import com.utp.gajog.repository.AsistenciaConsultaRepository;
import com.utp.gajog.repository.HorarioRepository;
import com.utp.gajog.repository.InstructorRepository;
import com.utp.gajog.repository.SesionClaseRepository;
import com.utp.gajog.repository.UsuarioRepository;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 *
 * @author JOAQUIN
 */
@Service
public class SesionClaseService {

    private static final ZoneId ZONA = ZoneId.of("America/Lima");
    private static final Locale LOCALE_PE = Locale.forLanguageTag("es-PE");
    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("HH:mm");
    private static final int MOTIVO_MIN = 5;
    private static final int MOTIVO_MAX = 200;

    private final HorarioRepository horarioRepository;
    private final SesionClaseRepository sesionClaseRepository;
    private final AsistenciaConsultaRepository asistenciaConsultaRepository;
    private final UsuarioRepository usuarioRepository;
    private final InstructorRepository instructorRepository;
    private final int diasAtras;
    private final int diasEdicion;
    private final boolean restringirInstructorSinPerfil;

    @Autowired
    public SesionClaseService(
            HorarioRepository horarioRepository,
            SesionClaseRepository sesionClaseRepository,
            AsistenciaConsultaRepository asistenciaConsultaRepository,
            UsuarioRepository usuarioRepository,
            InstructorRepository instructorRepository,
            @Value("${gajog.asistencia.dias-atras:30}") int diasAtras,
            @Value("${gajog.asistencia.dias-edicion:7}") int diasEdicion,
            @Value("${gajog.asistencia.restringir-instructor-sin-perfil:false}") boolean restringirInstructorSinPerfil) {
        this.horarioRepository = horarioRepository;
        this.sesionClaseRepository = sesionClaseRepository;
        this.asistenciaConsultaRepository = asistenciaConsultaRepository;
        this.usuarioRepository = usuarioRepository;
        this.instructorRepository = instructorRepository;
        this.diasAtras = Math.max(0, diasAtras);
        this.diasEdicion = Math.max(0, diasEdicion);
        this.restringirInstructorSinPerfil = restringirInstructorSinPerfil;
    }

    public int getDiasAtras() {
        return diasAtras;
    }

    public int getDiasEdicion() {
        return diasEdicion;
    }

    /** Indica si el usuario autenticado posee rol ADMINISTRADOR. */
    public boolean esAdministrador() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return false;
        }
        for (GrantedAuthority permiso : auth.getAuthorities()) {
            if ("ROLE_ADMINISTRADOR".equals(permiso.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Indica si el usuario autenticado puede editar o cancelar una clase de la fecha indicada.
     * ADMINISTRADOR no tiene límite; INSTRUCTOR tiene ventana de N días (gajog.asistencia.dias-edicion).
     */
    public boolean puedeEditarFecha(LocalDate fechaClase) {
        if (fechaClase == null) {
            return false;
        }
        if (esAdministrador()) {
            return true;
        }
        LocalDate hoy = LocalDate.now(ZONA);
        LocalDate limite = hoy.minusDays(diasEdicion);
        return !fechaClase.isBefore(limite);
    }

    /** Valida que el usuario actual pueda editar/cancelar la fecha dada; si no, lanza excepción clara. */
    public void exigirVentanaEdicion(LocalDate fechaClase) {
        if (!puedeEditarFecha(fechaClase)) {
            throw new IllegalStateException(
                    "Solo puedes modificar clases de los últimos "
                    + diasEdicion + " días. Solicita el cambio a un administrador.");
        }
    }

    /**
     * Comprueba si el usuario autenticado puede acceder al grupo indicado (P8 / H16).
     * Si el usuario es INSTRUCTOR y tiene perfil en la tabla instructores, solo puede acceder
     * a sus propios grupos.
     */
    @Transactional(readOnly = true)
    public void exigirAccesoAGrupo(Grupo grupo) {
        if (grupo == null) {
            throw new IllegalArgumentException("El grupo seleccionado no existe.");
        }
        AccesoInstructor acceso = resolverAccesoInstructor();
        if (acceso.bloqueadoSinPerfil()) {
            throw new IllegalStateException(
                    "Tu cuenta de instructor no está vinculada a ningún perfil de instructor.");
        }
        if (acceso.instructorIdRestringido() != null) {
            Long dueno = grupo.getInstructor() != null ? grupo.getInstructor().getId() : null;
            if (!Objects.equals(dueno, acceso.instructorIdRestringido())) {
                throw new IllegalStateException(
                        "No tienes permiso para gestionar la asistencia de un grupo asignado a otro instructor.");
            }
        }
    }

    /**
     * Lista todos los grupos ACTIVOS que tienen al menos un horario, ordenados por nombre.
     * Si el usuario autenticado es un instructor con perfil vinculado, filtra solo sus grupos (P8).
     */
    @Transactional(readOnly = true)
    public List<OpcionClaseDTO> listarClasesDisponibles() {
        AccesoInstructor acceso = resolverAccesoInstructor();
        if (acceso.bloqueadoSinPerfil()) {
            return List.of();
        }

        List<Horario> horarios = horarioRepository.findActivosConDetalle();
        Map<Long, OpcionClaseDTO> porGrupo = new LinkedHashMap<>();

        for (Horario horario : horarios) {
            Grupo grupo = horario.getGrupo();
            if (grupo == null || !Boolean.TRUE.equals(grupo.getActivo()) || porGrupo.containsKey(grupo.getId())) {
                continue;
            }
            Instructor instructor = grupo.getInstructor();
            Long instructorId = instructor != null ? instructor.getId() : null;

            if (acceso.instructorIdRestringido() != null
                    && !Objects.equals(instructorId, acceso.instructorIdRestringido())) {
                continue;
            }

            String categoria = grupo.getCategoria() != null ? grupo.getCategoria().getNombre() : "";
            String etiqueta = categoria.isEmpty()
                    ? grupo.getNombre()
                    : grupo.getNombre() + " · " + categoria;

            String nombreInstructor = instructor != null && instructor.getPersona() != null
                    ? instructor.getPersona().getNombres() + " " + instructor.getPersona().getApellidos()
                    : "-";

            porGrupo.put(grupo.getId(), new OpcionClaseDTO(
                    grupo.getId(),
                    grupo.getNombre(),
                    categoria,
                    instructorId,
                    nombreInstructor,
                    etiqueta));
        }

        return List.copyOf(porGrupo.values());
    }

    /**
     * Genera las fechas válidas para el grupo elegido desde hoy hacia atrás (hasta diasAtras),
     * en orden descendente y nunca futuras.
     */
    @Transactional(readOnly = true)
    public List<OpcionFechaSesionDTO> listarFechasDisponibles(Long grupoId) {
        if (grupoId == null) {
            return List.of();
        }

        List<Horario> horarios = horarioRepository.findActivosPorGrupoConDetalle(grupoId);
        if (horarios.isEmpty()) {
            return List.of();
        }
        exigirAccesoAGrupo(horarios.get(0).getGrupo());

        LocalDate hoy = LocalDate.now(ZONA);
        LocalDate desde = hoy.minusDays(diasAtras);

        Map<DayOfWeek, List<Horario>> porDia = new HashMap<>();
        for (Horario horario : horarios) {
            if (!horarioValido(horario)) {
                continue;
            }
            DayOfWeek dia = convertirDia(horario.getDiaSemana());
            porDia.computeIfAbsent(dia, k -> new ArrayList<>()).add(horario);
        }
        porDia.values().forEach(lista -> lista.sort(Comparator.comparing(Horario::getHoraInicio)));

        List<SesionClase> sesionesVentana = sesionClaseRepository
                .findByHorario_Grupo_IdAndFechaBetween(grupoId, desde, hoy);

        Map<String, SesionClase> sesionesPorClave = new HashMap<>();
        List<Long> sesionIds = new ArrayList<>();
        for (SesionClase sesion : sesionesVentana) {
            if (sesion.getHorario() == null || sesion.getFecha() == null) {
                continue;
            }
            String clave = construirClave(sesion.getHorario().getId(), sesion.getFecha());
            sesionesPorClave.putIfAbsent(clave, sesion);
            if (sesion.getId() != null) {
                sesionIds.add(sesion.getId());
            }
        }

        Set<Long> sesionesConAsistencia = sesionIds.isEmpty()
                ? Set.of()
                : new HashSet<>(asistenciaConsultaRepository.findSesionIdsConAsistencia(sesionIds));

        List<OpcionFechaSesionDTO> opciones = new ArrayList<>();
        for (LocalDate fecha = hoy; !fecha.isBefore(desde); fecha = fecha.minusDays(1)) {
            List<Horario> delDia = porDia.get(fecha.getDayOfWeek());
            if (delDia == null || delDia.isEmpty()) {
                continue;
            }

            for (Horario horario : delDia) {
                String clave = construirClave(horario.getId(), fecha);
                SesionClase sesion = sesionesPorClave.get(clave);
                Long sesionId = sesion != null ? sesion.getId() : null;
                EstadoSesionClase estado = sesion != null ? sesion.getEstado() : null;
                boolean cancelada = estado == EstadoSesionClase.CANCELADA;
                boolean conAsistencia = sesionId != null && sesionesConAsistencia.contains(sesionId);

                opciones.add(new OpcionFechaSesionDTO(
                        clave,
                        horario.getId(),
                        fecha,
                        horario.getHoraInicio(),
                        horario.getHoraFin(),
                        sesionId,
                        estado,
                        conAsistencia,
                        cancelada,
                        construirEtiquetaFecha(fecha, horario.getHoraInicio(), horario.getHoraFin(),
                                cancelada, conAsistencia)));
            }
        }

        return List.copyOf(opciones);
    }

    /** Detecta si existe una clase en curso ahora (respetando restricción del instructor). */
    @Transactional(readOnly = true)
    public Optional<ClaseEnCurso> detectarClaseEnCurso() {
        AccesoInstructor acceso = resolverAccesoInstructor();
        if (acceso.bloqueadoSinPerfil()) {
            return Optional.empty();
        }

        LocalDate hoy = LocalDate.now(ZONA);
        LocalTime ahora = LocalTime.now(ZONA);
        DayOfWeek diaHoy = hoy.getDayOfWeek();

        return horarioRepository.findActivosConDetalle().stream()
                .filter(this::horarioValido)
                .filter(h -> acceso.instructorIdRestringido() == null
                        || (h.getGrupo().getInstructor() != null
                                && Objects.equals(h.getGrupo().getInstructor().getId(),
                                        acceso.instructorIdRestringido())))
                .filter(h -> convertirDia(h.getDiaSemana()) == diaHoy)
                .filter(h -> !ahora.isBefore(h.getHoraInicio()) && ahora.isBefore(h.getHoraFin()))
                .findFirst()
                .map(h -> new ClaseEnCurso(
                        h.getGrupo().getId(),
                        construirClave(h.getId(), hoy)));
    }

    /**
     * Valida en servidor la clave horarioId|yyyy-MM-dd y comprueba pertenencia al grupo,
     * acceso del instructor, día de la semana y ventana de fechas.
     */
    @Transactional(readOnly = true)
    public SeleccionClaseFecha validarSeleccion(
            Long grupoId, String claveSesion, boolean permitirFueraDeVentanaSiExiste) {
        if (grupoId == null || claveSesion == null || claveSesion.isBlank()) {
            throw new IllegalArgumentException("Selecciona una clase y una fecha válidas.");
        }

        ClaveParseada parseada = parsearClave(claveSesion);
        Horario horario = horarioRepository.findActivosPorGrupoConDetalle(grupoId).stream()
                .filter(h -> h.getId().equals(parseada.horarioId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "La fecha seleccionada no corresponde a la clase elegida."));

        exigirAccesoAGrupo(horario.getGrupo());
        validarHorarioYFecha(horario, parseada.fecha(), permitirFueraDeVentanaSiExiste);

        Optional<SesionClase> sesionExistente = buscarSesionUnica(horario.getId(), parseada.fecha());
        return new SeleccionClaseFecha(
                horario.getGrupo(),
                horario,
                parseada.fecha(),
                construirClave(horario.getId(), parseada.fecha()),
                sesionExistente.orElse(null));
    }

    /** Obtiene una sesión existente para pantalla validando acceso del instructor. */
    @Transactional(readOnly = true)
    public Optional<SesionClase> obtenerSesionParaPantalla(Long sesionId) {
        if (sesionId == null) {
            return Optional.empty();
        }
        Optional<SesionClase> sesionOpt = sesionClaseRepository.buscarParaPantalla(sesionId);
        sesionOpt.ifPresent(s -> exigirAccesoAGrupo(s.getHorario().getGrupo()));
        return sesionOpt;
    }

    /**
     * Crea o recupera la sesión de forma idempotente bajo bloqueo pesimista del horario.
     * Se invoca dentro de la misma transacción del POST que guarda asistencia.
     */
    @Transactional
    public SesionClase obtenerOCrearSesionParaGuardar(Long horarioId, LocalDate fecha) {
        if (horarioId == null || fecha == null) {
            throw new IllegalArgumentException("Selecciona una clase y una fecha válidas.");
        }

        Horario horario = horarioRepository
                .findByIdConBloqueo(horarioId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "El horario seleccionado no existe."));

        if (!Boolean.TRUE.equals(horario.getGrupo().getActivo())) {
            throw new IllegalStateException("El grupo seleccionado está inactivo.");
        }

        exigirAccesoAGrupo(horario.getGrupo());
        exigirVentanaEdicion(fecha);
        validarHorarioYFecha(horario, fecha, true);

        Optional<SesionClase> existenteOpt = buscarSesionUnica(horario.getId(), fecha);
        if (existenteOpt.isPresent()) {
            SesionClase existente = existenteOpt.get();
            if (existente.getEstado() == EstadoSesionClase.CANCELADA) {
                throw new IllegalStateException(
                        "La sesión de ese horario y fecha está cancelada.");
            }
            return existente;
        }

        Instructor instructor = horario.getGrupo().getInstructor();
        if (instructor == null) {
            throw new IllegalStateException(
                    "El grupo no tiene un instructor asignado.");
        }

        SesionClase sesion = new SesionClase();
        sesion.setHorario(horario);
        sesion.setInstructor(instructor);
        sesion.setFecha(fecha);
        sesion.setHoraInicio(horario.getHoraInicio());
        sesion.setHoraFin(horario.getHoraFin());
        sesion.setEstado(EstadoSesionClase.PROGRAMADA);

        return sesionClaseRepository.save(sesion);
    }

    /**
     * Cancela una sesión de clase (feriado o imprevisto) bloqueando el registro de asistencia.
     * Es idempotente si ya estaba cancelada; impide cancelar clases que ya tienen asistencia registrada.
     */
    @Transactional
    public ResultadoCancelacion cancelarSesion(Long grupoId, String claveSesion, String motivo) {
        String motivoLimpio = validarMotivo(motivo);
        SeleccionClaseFecha seleccion = validarSeleccion(grupoId, claveSesion, true);
        exigirVentanaEdicion(seleccion.fecha());

        Horario horario = horarioRepository
                .findByIdConBloqueo(seleccion.horario().getId())
                .orElseThrow(() -> new IllegalArgumentException("El horario seleccionado no existe."));

        Optional<SesionClase> existenteOpt = buscarSesionUnica(horario.getId(), seleccion.fecha());
        SesionClase sesion;

        if (existenteOpt.isPresent()) {
            sesion = sesionClaseRepository.findByIdConBloqueo(existenteOpt.get().getId())
                    .orElseThrow(() -> new IllegalStateException("La sesión no existe."));

            if (sesion.getEstado() == EstadoSesionClase.CANCELADA) {
                return new ResultadoCancelacion(sesion.getId(), true);
            }

            boolean tieneAsistencia = !asistenciaConsultaRepository
                    .findConAlumnoPorSesion(sesion.getId()).isEmpty();
            if (tieneAsistencia || sesion.getEstado() == EstadoSesionClase.FINALIZADA) {
                throw new IllegalStateException(
                        "No se puede cancelar una clase que ya tiene asistencia registrada.");
            }
        } else {
            Instructor instructor = horario.getGrupo().getInstructor();
            if (instructor == null) {
                throw new IllegalStateException("El grupo no tiene un instructor asignado.");
            }
            sesion = new SesionClase();
            sesion.setHorario(horario);
            sesion.setInstructor(instructor);
            sesion.setFecha(seleccion.fecha());
            sesion.setHoraInicio(horario.getHoraInicio());
            sesion.setHoraFin(horario.getHoraFin());
        }

        sesion.setEstado(EstadoSesionClase.CANCELADA);
        sesion.setMotivoCancelacion(motivoLimpio);
        sesion.setFechaCancelacion(LocalDateTime.now(ZONA));
        sesion.setCanceladoPor(AuditoriaAsistencia.usuarioActual());

        SesionClase guardada = sesionClaseRepository.save(sesion);

        AuditoriaAsistencia.confirmarAdvertencia("SESION_CANCELADA",
                "sesion=" + guardada.getId()
                + " grupo=" + horario.getGrupo().getId()
                + " horario=" + horario.getId()
                + " fecha=" + seleccion.fecha());

        return new ResultadoCancelacion(guardada.getId(), false);
    }

    /** Mantiene compatibilidad con el flujo previo si algún componente invoca abrirSesion. */
    @Transactional
    public Long abrirSesion(SesionClaseForm formulario) {
        if (formulario == null
                || formulario.getHorarioId() == null
                || formulario.getFecha() == null) {
            throw new IllegalArgumentException("Selecciona horario y fecha.");
        }
        return obtenerOCrearSesionParaGuardar(
                formulario.getHorarioId(), formulario.getFecha()).getId();
    }

    public static String construirClave(Long horarioId, LocalDate fecha) {
        return horarioId + "|" + fecha;
    }

    public static ClaveParseada parsearClave(String clave) {
        if (clave == null || !clave.contains("|")) {
            throw new IllegalArgumentException("El formato de la fecha de clase no es válido.");
        }
        String[] partes = clave.trim().split("\\|", -1);
        if (partes.length != 2) {
            throw new IllegalArgumentException("El formato de la fecha de clase no es válido.");
        }
        try {
            Long horarioId = Long.valueOf(partes[0]);
            LocalDate fecha = LocalDate.parse(partes[1]);
            if (horarioId <= 0) {
                throw new IllegalArgumentException("El horario indicado no es válido.");
            }
            return new ClaveParseada(horarioId, fecha);
        } catch (NumberFormatException | DateTimeParseException e) {
            throw new IllegalArgumentException("El formato de la fecha de clase no es válido.");
        }
    }

    public static String construirEtiquetaFecha(
            LocalDate fecha,
            LocalTime horaInicio,
            LocalTime horaFin,
            boolean cancelada,
            boolean tieneAsistencia) {
        String dia = fecha.getDayOfWeek().getDisplayName(TextStyle.FULL, LOCALE_PE);
        String diaCap = dia.isEmpty() ? "" : Character.toUpperCase(dia.charAt(0)) + dia.substring(1);
        StringBuilder sb = new StringBuilder();
        sb.append(diaCap)
                .append(' ')
                .append(fecha.format(FORMATO_FECHA))
                .append(" · ")
                .append(horaInicio.format(FORMATO_HORA))
                .append('–')
                .append(horaFin.format(FORMATO_HORA));
        if (cancelada) {
            sb.append(" · cancelada");
        } else if (tieneAsistencia) {
            sb.append(" · asistencia registrada");
        }
        return sb.toString();
    }

    /**
     * Resuelve el vínculo Usuario -> Persona -> Instructor para aplicar P8.
     * Solo restringe cuando el usuario autenticado es INSTRUCTOR (no ADMINISTRADOR).
     */
    private AccesoInstructor resolverAccesoInstructor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || esAdministrador()) {
            return AccesoInstructor.SIN_RESTRICCION;
        }

        boolean esInstructor = false;
        for (GrantedAuthority permiso : auth.getAuthorities()) {
            if ("ROLE_INSTRUCTOR".equals(permiso.getAuthority())) {
                esInstructor = true;
                break;
            }
        }
        if (!esInstructor) {
            return AccesoInstructor.SIN_RESTRICCION;
        }

        Optional<Usuario> usuarioOpt = usuarioRepository.findByNombreUsuario(auth.getName());
        if (usuarioOpt.isPresent() && usuarioOpt.get().getPersona() != null) {
            Long personaId = usuarioOpt.get().getPersona().getId();
            Optional<Instructor> instructorOpt = instructorRepository
                    .findAllByOrderByPersona_ApellidosAsc().stream()
                    .filter(i -> i.getPersona() != null && Objects.equals(i.getPersona().getId(), personaId))
                    .findFirst();
            if (instructorOpt.isPresent()) {
                return new AccesoInstructor(instructorOpt.get().getId(), false);
            }
        }

        // Usuario con rol INSTRUCTOR sin registro asociado en la tabla instructores.
        AuditoriaAsistencia.rechazar("ACCESO_INSTRUCTOR", null, null,
                "Usuario INSTRUCTOR sin perfil en tabla instructores; restringir=" + restringirInstructorSinPerfil);
        return restringirInstructorSinPerfil
                ? new AccesoInstructor(null, true)
                : AccesoInstructor.SIN_RESTRICCION;
    }

    private String validarMotivo(String motivo) {
        String limpio = motivo == null ? "" : motivo.trim();
        if (limpio.length() < MOTIVO_MIN || limpio.length() > MOTIVO_MAX) {
            throw new IllegalArgumentException(
                    "Ingresa un motivo de cancelación de entre "
                    + MOTIVO_MIN + " y " + MOTIVO_MAX + " caracteres.");
        }
        return limpio;
    }

    private Optional<SesionClase> buscarSesionUnica(Long horarioId, LocalDate fecha) {
        List<SesionClase> existentes = sesionClaseRepository.findByHorario_IdAndFecha(horarioId, fecha);
        if (existentes.size() > 1) {
            throw new IllegalStateException(
                    "Existen sesiones duplicadas para ese horario y fecha.");
        }
        return existentes.isEmpty() ? Optional.empty() : Optional.of(existentes.get(0));
    }

    private void validarHorarioYFecha(
            Horario horario, LocalDate fecha, boolean permitirFueraDeVentanaSiExiste) {
        if (!horarioValido(horario)) {
            throw new IllegalStateException(
                    "El horario tiene datos incompletos o inválidos.");
        }

        LocalDate hoy = LocalDate.now(ZONA);
        if (fecha.isAfter(hoy)) {
            throw new IllegalArgumentException(
                    "No se puede consultar ni registrar asistencia de una fecha futura.");
        }

        DayOfWeek diaEsperado = convertirDia(horario.getDiaSemana());
        if (fecha.getDayOfWeek() != diaEsperado) {
            throw new IllegalArgumentException(
                    "La fecha seleccionada no corresponde al día del horario.");
        }

        LocalDate limiteAntiguo = hoy.minusDays(diasAtras);
        if (fecha.isBefore(limiteAntiguo)) {
            boolean yaExiste = permitirFueraDeVentanaSiExiste
                    && !sesionClaseRepository.findByHorario_IdAndFecha(horario.getId(), fecha).isEmpty();
            if (!yaExiste) {
                throw new IllegalArgumentException(
                        "La fecha seleccionada está fuera del rango permitido de "
                        + diasAtras + " días.");
            }
        }
    }

    private boolean horarioValido(Horario horario) {
        return horario != null
                && horario.getDiaSemana() != null
                && horario.getHoraInicio() != null
                && horario.getHoraFin() != null
                && horario.getHoraFin().isAfter(horario.getHoraInicio());
    }

    public static DayOfWeek convertirDia(DiaSemana dia) {
        return switch (dia) {
            case LUNES -> DayOfWeek.MONDAY;
            case MARTES -> DayOfWeek.TUESDAY;
            case MIERCOLES -> DayOfWeek.WEDNESDAY;
            case JUEVES -> DayOfWeek.THURSDAY;
            case VIERNES -> DayOfWeek.FRIDAY;
            case SABADO -> DayOfWeek.SATURDAY;
            case DOMINGO -> DayOfWeek.SUNDAY;
        };
    }

    private record AccesoInstructor(Long instructorIdRestringido, boolean bloqueadoSinPerfil) {
        static final AccesoInstructor SIN_RESTRICCION = new AccesoInstructor(null, false);
    }

    public record ClaveParseada(Long horarioId, LocalDate fecha) {
    }

    public record ClaseEnCurso(Long grupoId, String claveSesion) {
    }

    public record SeleccionClaseFecha(
            Grupo grupo,
            Horario horario,
            LocalDate fecha,
            String clave,
            SesionClase sesionExistente) {
    }

    public record ResultadoCancelacion(Long sesionId, boolean yaCancelada) {
    }
}