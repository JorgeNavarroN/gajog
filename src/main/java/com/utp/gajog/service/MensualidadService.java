/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.utp.gajog.service;

import com.utp.gajog.dto.ResumenMensualidadesDTO;
import com.utp.gajog.enums.EstadoAlumno;
import com.utp.gajog.enums.EstadoMatricula;
import com.utp.gajog.enums.EstadoMensualidad;
import com.utp.gajog.enums.EstadoPago;
import com.utp.gajog.enums.MedioPago;
import com.utp.gajog.enums.TipoPago;
import com.utp.gajog.model.Alumno;
import com.utp.gajog.model.Mensualidad;
import com.utp.gajog.model.Pago;
import com.utp.gajog.model.Tarifa;
import com.utp.gajog.repository.MatriculaAsistenciaRepository;
import com.utp.gajog.repository.MensualidadRepository;
import com.utp.gajog.repository.PagoMensualidadRepository;
import com.utp.gajog.repository.TarifaRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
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
public class MensualidadService {

    private static final ZoneId ZONA = ZoneId.of("America/Lima");
    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final int MOTIVO_MIN = 5;
    private static final int MOTIVO_MAX = 200;
    private static final int BUSQUEDA_MAX = 100;
    private static final List<EstadoMensualidad> ESTADOS_PENDIENTES = List.of(
            EstadoMensualidad.PENDIENTE,
            EstadoMensualidad.VENCIDA);

    private final MensualidadRepository mensualidadRepository;
    private final PagoMensualidadRepository pagoMensualidadRepository;
    private final MatriculaAsistenciaRepository matriculaAsistenciaRepository;
    private final TarifaRepository tarifaRepository;
    private final boolean anularSoloAdmin;

    @Autowired
    public MensualidadService(
            MensualidadRepository mensualidadRepository,
            PagoMensualidadRepository pagoMensualidadRepository,
            MatriculaAsistenciaRepository matriculaAsistenciaRepository,
            TarifaRepository tarifaRepository,
            @Value("${gajog.mensualidades.anular-solo-admin:false}") boolean anularSoloAdmin) {
        this.mensualidadRepository = mensualidadRepository;
        this.pagoMensualidadRepository = pagoMensualidadRepository;
        this.matriculaAsistenciaRepository = matriculaAsistenciaRepository;
        this.tarifaRepository = tarifaRepository;
        this.anularSoloAdmin = anularSoloAdmin;
    }

    public boolean isAnularSoloAdmin() {
        return anularSoloAdmin;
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

    /** Indica si el usuario autenticado puede anular pagos o eliminar cuotas según la política configurada. */
    public boolean puedeAnularOEliminar() {
        return !anularSoloAdmin || esAdministrador();
    }

    /**
     * Devuelve los años con mensualidades en BD unidos al año actual,
     * en orden descendente. Garantiza que el selector siempre tenga opciones.
     */
    @Transactional(readOnly = true)
    public List<Integer> listarAniosDisponibles() {
        Set<Integer> anios = new TreeSet<>(Comparator.reverseOrder());
        anios.add(LocalDate.now(ZONA).getYear());
        List<Integer> enBd = mensualidadRepository.findAniosDisponibles();
        if (enBd != null) {
            for (Integer anio : enBd) {
                if (anio != null) {
                    anios.add(anio);
                }
            }
        }
        return List.copyOf(anios);
    }

    @Transactional(readOnly = true)
    public List<Mensualidad> listarMensualidades(int anio, int mes) {
        validarPeriodo(anio, mes);

        return mensualidadRepository
                .findByAnioAndMesOrderByAlumno_Persona_ApellidosAsc(
                        anio, mes);
    }

    /** Resumen del período (mes=0 abarca todos los meses del año). */
    @Transactional(readOnly = true)
    public ResumenMensualidadesDTO obtenerResumen(int anio, int mes) {
        validarPeriodoConsulta(anio, mes);

        long pagadas = mensualidadRepository.contarPorPeriodoYEstado(
                anio, mes, EstadoMensualidad.PAGADA);
        long pendientes = mensualidadRepository.contarPorPeriodoYEstados(
                anio, mes, ESTADOS_PENDIENTES);
        long vencidas = mensualidadRepository.contarPorPeriodoYEstado(
                anio, mes, EstadoMensualidad.VENCIDA);

        BigDecimal totalCobrado = valorSeguro(
                mensualidadRepository.sumarMontoPorPeriodoYEstado(
                        anio, mes, EstadoMensualidad.PAGADA));
        BigDecimal totalPorCobrar = valorSeguro(
                mensualidadRepository.sumarMontoPorPeriodoYEstados(
                        anio, mes, ESTADOS_PENDIENTES));

        return new ResumenMensualidadesDTO(
                pagadas, pendientes, vencidas, totalCobrado, totalPorCobrar);
    }

    /** Lista paginada de cuotas pendientes/vencidas con filtro de período (mes=0 todos) y búsqueda q. */
    @Transactional(readOnly = true)
    public Page<Mensualidad> listarPendientesPaginado(
            int anio, int mes, String q, int paginaBaseCero, int tamanoPagina) {
        validarPeriodoConsulta(anio, mes);
        String filtro = normalizarBusqueda(q);
        int pagina = Math.max(0, paginaBaseCero);
        int tamano = Math.max(1, tamanoPagina);

        return mensualidadRepository.buscarPendientesPaginado(
                anio, mes, ESTADOS_PENDIENTES, filtro, PageRequest.of(pagina, tamano));
    }

    /** Cuotas pendientes del período para el selector del modal de nuevo pago. */
    @Transactional(readOnly = true)
    public List<Mensualidad> listarPendientesParaSelector(int anio, int mes) {
        validarPeriodoConsulta(anio, mes);
        return mensualidadRepository.buscarPendientesParaSelector(
                anio, mes, ESTADOS_PENDIENTES);
    }

    /** Lista paginada de pagos registrados o anulados (los anulados se restringen en el controlador/servicio). */
    @Transactional(readOnly = true)
    public Page<Pago> listarPagosPaginado(
            int anio, int mes, String q, EstadoPago estadoPago, int paginaBaseCero, int tamanoPagina) {
        validarPeriodoConsulta(anio, mes);
        EstadoPago estadoSeguro = estadoPago == null ? EstadoPago.REGISTRADO : estadoPago;
        if (estadoSeguro == EstadoPago.ANULADO && !esAdministrador()) {
            throw new IllegalStateException(
                    "Solo un administrador puede consultar el historial de pagos anulados.");
        }

        String filtro = normalizarBusqueda(q);
        int pagina = Math.max(0, paginaBaseCero);
        int tamano = Math.max(1, tamanoPagina);

        return pagoMensualidadRepository.buscarPagosPaginado(
                anio, mes, TipoPago.MENSUALIDAD, estadoSeguro, filtro, PageRequest.of(pagina, tamano));
    }

    @Transactional(readOnly = true)
    public List<Pago> listarPagos(int anio, int mes) {
        validarPeriodo(anio, mes);

        return pagoMensualidadRepository
                .findByMensualidad_AnioAndMensualidad_MesAndTipoPagoAndEstadoOrderByFechaPagoDesc(
                        anio,
                        mes,
                        TipoPago.MENSUALIDAD,
                        EstadoPago.REGISTRADO);
    }

    /**
     * Valida una cuota recibida por enlace desde Asistencia (?registrar=id).
     * Devuelve vacío si no existe, ya está pagada o no pertenece al período mostrado.
     */
    @Transactional(readOnly = true)
    public Optional<Mensualidad> buscarCuotaPendienteEnPeriodo(Long mensualidadId, int anio, int mes) {
        if (mensualidadId == null) {
            return Optional.empty();
        }
        return mensualidadRepository.findById(mensualidadId)
                .filter(m -> m.getEstado() != EstadoMensualidad.PAGADA)
                .filter(m -> Integer.valueOf(anio).equals(m.getAnio()))
                .filter(m -> mes == 0 || Integer.valueOf(mes).equals(m.getMes()));
    }

    /**
     * Genera las mensualidades del período indicado para todos los alumnos ACTIVOS
     * con matrícula ACTIVA que todavía no tienen cuota en ese mes/año.
     * Reutiliza la misma regla de tarifa vigente y fecha de vencimiento (último día del mes)
     * que RegistroMatriculaService. Es idempotente y devuelve la cantidad creada.
     */
    @Transactional
    public int generarMensualidadesDelMes(YearMonth periodo) {
        if (periodo == null) {
            throw new IllegalArgumentException("Indica un período válido para generar mensualidades.");
        }
        validarPeriodo(periodo.getYear(), periodo.getMonthValue());

        LocalDate hoy = LocalDate.now(ZONA);
        Tarifa tarifa = obtenerTarifaMensualVigente(hoy);
        LocalDate fechaVencimiento = periodo.atEndOfMonth();

        List<Alumno> alumnosActivos = matriculaAsistenciaRepository
                .findAlumnosActivosConMatriculaActiva(
                        EstadoMatricula.ACTIVA,
                        EstadoAlumno.ACTIVO);

        Set<Long> yaConCuota = new HashSet<>(
                mensualidadRepository.findAlumnoIdsPorPeriodo(
                        periodo.getYear(), periodo.getMonthValue()));

        int creadas = 0;
        for (Alumno alumno : alumnosActivos) {
            if (alumno == null || alumno.getId() == null) {
                continue;
            }
            if (yaConCuota.contains(alumno.getId())) {
                continue;
            }
            // Doble verificación defensiva frente a la restricción única (alumno_id, anio, mes).
            if (mensualidadRepository.findByAlumno_IdAndAnioAndMes(
                    alumno.getId(), periodo.getYear(), periodo.getMonthValue()).isPresent()) {
                yaConCuota.add(alumno.getId());
                continue;
            }

            Mensualidad cuota = new Mensualidad();
            cuota.setAlumno(alumno);
            cuota.setAnio(periodo.getYear());
            cuota.setMes(periodo.getMonthValue());
            cuota.setMonto(tarifa.getMonto());
            cuota.setFechaVencimiento(fechaVencimiento);
            cuota.setEstado(EstadoMensualidad.PENDIENTE);

            mensualidadRepository.save(cuota);
            yaConCuota.add(alumno.getId());
            creadas++;
        }

        AuditoriaMensualidades.confirmar("MENSUALIDADES_GENERADAS",
                "periodo=" + periodo + " creadas=" + creadas
                + " tarifa=" + tarifa.getMonto().toPlainString());

        return creadas;
    }

    /** Calcula los días transcurridos desde el vencimiento (0 si aún no vence). */
    public long calcularDiasAtraso(Mensualidad mensualidad) {
        if (mensualidad == null
                || mensualidad.getEstado() != EstadoMensualidad.VENCIDA
                || mensualidad.getFechaVencimiento() == null) {
            return 0;
        }
        LocalDate hoy = LocalDate.now(ZONA);
        long dias = ChronoUnit.DAYS.between(mensualidad.getFechaVencimiento(), hoy);
        return Math.max(0, dias);
    }

    @Transactional
    public Pago registrarPago(
            Long mensualidadId,
            BigDecimal monto,
            MedioPago medioPago,
            LocalDate fechaPago) {

        validarPago(mensualidadId, monto, medioPago, fechaPago);

        Mensualidad mensualidad = mensualidadRepository
                .findByIdConBloqueo(mensualidadId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "La mensualidad seleccionada no existe."));

        if (mensualidad.getEstado() == EstadoMensualidad.PAGADA
                || !pagoMensualidadRepository.findByMensualidad_IdAndEstado(
                        mensualidadId, EstadoPago.REGISTRADO).isEmpty()) {
            throw new IllegalStateException(
                    "Esta mensualidad ya tiene un pago registrado.");
        }

        if (mensualidad.getMonto() == null
                || mensualidad.getMonto().signum() <= 0) {
            throw new IllegalStateException(
                    "La mensualidad no tiene un importe válido.");
        }

        if (monto.compareTo(mensualidad.getMonto()) != 0) {
            throw new IllegalArgumentException(
                    "El monto debe ser igual al importe de la mensualidad: S/ "
                    + mensualidad.getMonto().toPlainString());
        }

        Pago pago = new Pago();
        pago.setAlumno(mensualidad.getAlumno());
        pago.setMensualidad(mensualidad);
        pago.setTipoPago(TipoPago.MENSUALIDAD);
        pago.setMonto(monto);
        pago.setMedioPago(medioPago);
        pago.setFechaPago(fechaPago.atStartOfDay());
        pago.setEstado(EstadoPago.REGISTRADO);

        Pago guardado = pagoMensualidadRepository.save(pago);

        mensualidad.setEstado(EstadoMensualidad.PAGADA);
        mensualidadRepository.save(mensualidad);

        AuditoriaMensualidades.confirmar("PAGO_REGISTRADO",
                "pago=" + guardado.getId()
                + " mensualidad=" + mensualidad.getId()
                + " alumno=" + mensualidad.getAlumno().getId()
                + " monto=" + monto.toPlainString()
                + " medio=" + medioPago);

        return guardado;
    }

    @Transactional(readOnly = true)
    public Pago obtenerPagoMensualidad(Long pagoId) {
        if (pagoId == null) {
            throw new IllegalArgumentException("El pago indicado no es válido.");
        }

        Pago pago = pagoMensualidadRepository.findById(pagoId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "El pago no existe."));

        validarPagoEditable(pago);

        // Carga los datos necesarios mientras la transacción está abierta.
        pago.getAlumno().getPersona().getNombres();
        pago.getAlumno().getPersona().getApellidos();
        pago.getAlumno().getFechaIngreso();
        pago.getMensualidad().getAnio();
        pago.getMensualidad().getMes();

        return pago;
    }

    @Transactional
    public void editarPago(
            Long pagoId,
            MedioPago medioPago,
            LocalDate fechaPago) {

        if (pagoId == null) {
            throw new IllegalArgumentException("El pago indicado no es válido.");
        }

        // Bloquea pago y luego mensualidad para evitar ediciones simultáneas con anulación.
        Pago pago = pagoMensualidadRepository.findByIdConBloqueo(pagoId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "El pago no existe."));

        validarPagoEditable(pago);

        mensualidadRepository.findByIdConBloqueo(pago.getMensualidad().getId())
                .orElseThrow(() -> new IllegalStateException(
                        "La mensualidad asociada al pago no existe."));

        if (medioPago == null) {
            throw new IllegalArgumentException(
                    "Selecciona el medio de pago.");
        }

        if (fechaPago == null
                || fechaPago.isAfter(LocalDate.now(ZONA))) {
            throw new IllegalArgumentException(
                    "Selecciona una fecha de pago válida, que no sea futura.");
        }

        LocalDate fechaIngreso = pago.getAlumno().getFechaIngreso();
        if (fechaIngreso != null && fechaPago.isBefore(fechaIngreso)) {
            throw new IllegalArgumentException(
                    "La fecha de pago no puede ser anterior a la fecha de ingreso del alumno ("
                    + fechaIngreso.format(FORMATO_FECHA) + ").");
        }

        pago.setMedioPago(medioPago);

        // Conserva la hora registrada y corrige solamente la fecha.
        pago.setFechaPago(
                fechaPago.atTime(pago.getFechaPago().toLocalTime()));

        pagoMensualidadRepository.save(pago);

        AuditoriaMensualidades.confirmar("PAGO_EDITADO",
                "pago=" + pago.getId()
                + " mensualidad=" + pago.getMensualidad().getId()
                + " medio=" + medioPago
                + " fecha=" + fechaPago);
    }

    /**
     * Anula lógicamente un pago de mensualidad conservando trazabilidad.
     * Es idempotente: si el pago ya estaba anulado, informa sin lanzar error 500 ni duplicar cambios.
     */
    @Transactional
    public ResultadoAnulacion anularPago(Long pagoId, String motivo) {
        exigirPermisoAnularOEliminar();

        if (pagoId == null) {
            throw new IllegalArgumentException("El pago indicado no es válido.");
        }

        String motivoLimpio = validarMotivo(motivo);

        // Orden de bloqueo consistente: pago -> mensualidad (evita interbloqueos).
        Pago pago = pagoMensualidadRepository.findByIdConBloqueo(pagoId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "El pago seleccionado no existe."));

        if (pago.getTipoPago() != TipoPago.MENSUALIDAD
                || pago.getMensualidad() == null) {
            throw new IllegalArgumentException(
                    "Solo se pueden anular pagos de mensualidad desde este módulo.");
        }

        Mensualidad mensualidad = mensualidadRepository
                .findByIdConBloqueo(pago.getMensualidad().getId())
                .orElseThrow(() -> new IllegalStateException(
                        "La mensualidad asociada al pago no existe."));

        // Idempotencia ante doble envío o recarga repetida.
        if (pago.getEstado() == EstadoPago.ANULADO) {
            return new ResultadoAnulacion(true, mensualidad.getEstado());
        }

        LocalDate hoy = LocalDate.now(ZONA);
        EstadoMensualidad estadoRestaurado = mensualidad.getFechaVencimiento() != null
                && mensualidad.getFechaVencimiento().isBefore(hoy)
                ? EstadoMensualidad.VENCIDA
                : EstadoMensualidad.PENDIENTE;

        String usuario = AuditoriaMensualidades.usuarioActual();

        pago.setEstado(EstadoPago.ANULADO);
        pago.setMotivoAnulacion(motivoLimpio);
        pago.setFechaAnulacion(LocalDateTime.now(ZONA));
        pago.setAnuladoPor(usuario);
        pagoMensualidadRepository.save(pago);

        mensualidad.setEstado(estadoRestaurado);
        mensualidadRepository.save(mensualidad);

        AuditoriaMensualidades.confirmarAdvertencia("PAGO_ANULADO",
                "pago=" + pago.getId()
                + " mensualidad=" + mensualidad.getId()
                + " alumno=" + mensualidad.getAlumno().getId()
                + " estadoRestaurado=" + estadoRestaurado);

        return new ResultadoAnulacion(false, estadoRestaurado);
    }

    /**
     * Elimina físicamente una cuota creada por error únicamente si no está pagada
     * y no tiene ningún pago asociado (ni registrado ni anulado) para resguardar el historial.
     */
    @Transactional
    public void eliminarMensualidad(Long mensualidadId) {
        exigirPermisoAnularOEliminar();

        if (mensualidadId == null) {
            throw new IllegalArgumentException("La mensualidad indicada no es válida.");
        }

        Mensualidad mensualidad = mensualidadRepository
                .findByIdConBloqueo(mensualidadId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "La mensualidad seleccionada no existe."));

        if (mensualidad.getEstado() == EstadoMensualidad.PAGADA) {
            throw new IllegalStateException(
                    "No se puede eliminar una cuota pagada. Anula el pago y deja la cuota pendiente.");
        }

        if (pagoMensualidadRepository.existsByMensualidad_Id(mensualidadId)) {
            throw new IllegalStateException(
                    "No se puede eliminar esta cuota porque tiene historial de pagos asociados. "
                    + "Anula el pago y deja la cuota pendiente.");
        }

        Long alumnoId = mensualidad.getAlumno().getId();
        Integer anio = mensualidad.getAnio();
        Integer mes = mensualidad.getMes();

        mensualidadRepository.delete(mensualidad);

        AuditoriaMensualidades.confirmarAdvertencia("MENSUALIDAD_ELIMINADA",
                "mensualidad=" + mensualidadId
                + " alumno=" + alumnoId
                + " periodo=" + anio + "-" + mes);
    }

    /** Misma regla de vigencia de tarifa que RegistroMatriculaService. */
    private Tarifa obtenerTarifaMensualVigente(LocalDate fecha) {
        List<Tarifa> vigentes = tarifaRepository
                .findByTipoPagoAndActivoTrue(TipoPago.MENSUALIDAD)
                .stream()
                .filter(t -> t.getFechaInicio() != null && !t.getFechaInicio().isAfter(fecha))
                .filter(t -> t.getFechaFin() == null || !t.getFechaFin().isBefore(fecha))
                .toList();

        if (vigentes.size() != 1) {
            throw new IllegalStateException(
                    "Debe existir exactamente una tarifa vigente de MENSUALIDAD.");
        }

        Tarifa tarifa = vigentes.get(0);
        if (tarifa.getMonto() == null || tarifa.getMonto().signum() <= 0) {
            throw new IllegalStateException(
                    "La tarifa de MENSUALIDAD debe tener un monto positivo.");
        }
        return tarifa;
    }

    private void exigirPermisoAnularOEliminar() {
        if (!puedeAnularOEliminar()) {
            throw new IllegalStateException(
                    "Solo un administrador está autorizado para anular pagos o eliminar cuotas.");
        }
    }

    private String validarMotivo(String motivo) {
        String limpio = motivo == null ? "" : motivo.trim();
        if (limpio.length() < MOTIVO_MIN || limpio.length() > MOTIVO_MAX) {
            throw new IllegalArgumentException(
                    "Ingresa un motivo de anulación de entre "
                    + MOTIVO_MIN + " y " + MOTIVO_MAX + " caracteres.");
        }
        return limpio;
    }

    private void validarPeriodo(int anio, int mes) {
        if (anio < 1900 || anio > 9999 || mes < 1 || mes > 12) {
            throw new IllegalArgumentException(
                    "Selecciona un año y mes válidos.");
        }

        YearMonth.of(anio, mes);
    }

    private void validarPeriodoConsulta(int anio, int mes) {
        if (anio < 1900 || anio > 9999 || mes < 0 || mes > 12) {
            throw new IllegalArgumentException(
                    "Selecciona un año y mes válidos.");
        }
    }

    private String normalizarBusqueda(String q) {
        if (q == null) {
            return "";
        }
        String limpio = q.trim();
        return limpio.length() <= BUSQUEDA_MAX ? limpio : limpio.substring(0, BUSQUEDA_MAX);
    }

    private static BigDecimal valorSeguro(BigDecimal monto) {
        return monto == null ? BigDecimal.ZERO : monto;
    }

    private void validarPago(
            Long mensualidadId,
            BigDecimal monto,
            MedioPago medioPago,
            LocalDate fechaPago) {

        if (mensualidadId == null) {
            throw new IllegalArgumentException(
                    "Selecciona una mensualidad.");
        }

        if (monto == null || monto.signum() <= 0) {
            throw new IllegalArgumentException(
                    "Ingresa un monto mayor que cero.");
        }

        if (monto.stripTrailingZeros().scale() > 2
                || monto.compareTo(new BigDecimal("99999999.99")) > 0) {
            throw new IllegalArgumentException(
                    "El monto debe tener como máximo dos decimales "
                    + "y no superar S/ 99999999.99.");
        }

        if (medioPago == null) {
            throw new IllegalArgumentException(
                    "Selecciona el medio de pago.");
        }

        if (fechaPago == null
                || fechaPago.isAfter(LocalDate.now(ZONA))) {
            throw new IllegalArgumentException(
                    "Selecciona una fecha de pago válida, "
                    + "que no sea futura.");
        }
    }

    private void validarPagoEditable(Pago pago) {
        if (pago.getTipoPago() != TipoPago.MENSUALIDAD
                || pago.getMensualidad() == null) {
            throw new IllegalArgumentException(
                    "El pago no corresponde a una mensualidad.");
        }

        if (pago.getEstado() != EstadoPago.REGISTRADO) {
            throw new IllegalStateException(
                    "No se puede editar un pago anulado.");
        }
    }

    /** Resultado de anular un pago para distinguir anulación efectiva de reenvío idempotente. */
    public record ResultadoAnulacion(boolean yaAnulado, EstadoMensualidad estadoMensualidad) {
    }
}