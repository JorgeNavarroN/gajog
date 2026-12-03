package com.utp.gajog.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.utp.gajog.dto.ResumenMensualidadesDTO;
import com.utp.gajog.enums.EstadoAlumno;
import com.utp.gajog.enums.EstadoMatricula;
import com.utp.gajog.enums.EstadoMensualidad;
import com.utp.gajog.enums.EstadoPago;
import com.utp.gajog.enums.MedioPago;
import com.utp.gajog.enums.TipoPago;
import com.utp.gajog.model.Alumno;
import com.utp.gajog.model.Matricula;
import com.utp.gajog.model.Mensualidad;
import com.utp.gajog.model.Pago;
import com.utp.gajog.model.Persona;
import com.utp.gajog.model.Tarifa;
import com.utp.gajog.support.RepositoriosMensualidadAsistencia;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.*;

class MensualidadServiceTest {

    private static final ZoneId ZONA = ZoneId.of("America/Lima");

    private RepositoriosMensualidadAsistencia.Mensualidades mensualidades;
    private RepositoriosMensualidadAsistencia.PagosMensualidad pagos;
    private RepositoriosMensualidadAsistencia.MatriculasModulo matriculas;
    private RepositoriosMensualidadAsistencia.TarifasModulo tarifas;
    private MensualidadService service;
    private LocalDate hoy;
    private Logger logger;
    private ListAppender<ILoggingEvent> captura;

    @BeforeEach
    void preparar() {
        mensualidades = new RepositoriosMensualidadAsistencia.Mensualidades();
        pagos = new RepositoriosMensualidadAsistencia.PagosMensualidad();
        matriculas = new RepositoriosMensualidadAsistencia.MatriculasModulo();
        tarifas = new RepositoriosMensualidadAsistencia.TarifasModulo();
        service = new MensualidadService(mensualidades, pagos, matriculas, tarifas, false);
        hoy = LocalDate.now(ZONA);

        Tarifa tarifaMensual = new Tarifa();
        tarifaMensual.setId(1L);
        tarifaMensual.setTipoPago(TipoPago.MENSUALIDAD);
        tarifaMensual.setMonto(new BigDecimal("100.00"));
        tarifaMensual.setFechaInicio(hoy.minusMonths(6));
        tarifaMensual.setActivo(true);
        tarifas.agregar(tarifaMensual);

        logger = (Logger) LoggerFactory.getLogger("MENSUALIDADES");
        captura = new ListAppender<>();
        captura.start();
        logger.addAppender(captura);

        autenticar("recepcion", "ROLE_RECEPCION");
    }

    @AfterEach
    void limpiar() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.setActualTransactionActive(false);
        SecurityContextHolder.clearContext();
        logger.detachAppender(captura);
        captura.stop();
    }

    @Test
    void anularPagoVigenteDevuelveCuotaAPendienteYPermiteVolverACobrar() {
        Alumno alumno = crearAlumno(1L, "Pérez", "Ana", hoy.minusMonths(2), EstadoAlumno.ACTIVO);
        Mensualidad cuota = crearMensualidad(10L, alumno, hoy.getYear(), hoy.getMonthValue(),
                hoy.plusDays(5), EstadoMensualidad.PENDIENTE);
        Pago pago = service.registrarPago(10L, new BigDecimal("100.00"), MedioPago.YAPE, hoy);

        MensualidadService.ResultadoAnulacion res = service.anularPago(
                pago.getId(), "Pago registrado al alumno equivocado");

        assertFalse(res.yaAnulado());
        assertEquals(EstadoMensualidad.PENDIENTE, res.estadoMensualidad());
        assertEquals(EstadoPago.ANULADO, pago.getEstado());
        assertEquals("Pago registrado al alumno equivocado", pago.getMotivoAnulacion());
        assertEquals("recepcion", pago.getAnuladoPor());
        assertNotNull(pago.getFechaAnulacion());
        assertEquals(EstadoMensualidad.PENDIENTE, cuota.getEstado());

        Pago nuevoPago = service.registrarPago(10L, new BigDecimal("100.00"), MedioPago.EFECTIVO, hoy);
        assertEquals(EstadoPago.REGISTRADO, nuevoPago.getEstado());
        assertEquals(EstadoMensualidad.PAGADA, cuota.getEstado());
    }

    @Test
    void anularPagoConVencimientoPasadoDevuelveCuotaAVencida() {
        Alumno alumno = crearAlumno(1L, "Quispe", "Luis", hoy.minusMonths(3), EstadoAlumno.ACTIVO);
        Mensualidad cuota = crearMensualidad(11L, alumno, hoy.getYear(), hoy.getMonthValue(),
                hoy.minusDays(3), EstadoMensualidad.VENCIDA);
        Pago pago = service.registrarPago(11L, new BigDecimal("100.00"), MedioPago.EFECTIVO, hoy);

        MensualidadService.ResultadoAnulacion res = service.anularPago(
                pago.getId(), "Error en el comprobante recibido");

        assertFalse(res.yaAnulado());
        assertEquals(EstadoMensualidad.VENCIDA, res.estadoMensualidad());
        assertEquals(EstadoMensualidad.VENCIDA, cuota.getEstado());
    }

    @Test
    void anularPagoEsIdempotenteYNoFallaEnSegundoIntento() {
        Alumno alumno = crearAlumno(1L, "Soto", "Diego", hoy.minusMonths(1), EstadoAlumno.ACTIVO);
        crearMensualidad(12L, alumno, hoy.getYear(), hoy.getMonthValue(),
                hoy.plusDays(4), EstadoMensualidad.PENDIENTE);
        Pago pago = service.registrarPago(12L, new BigDecimal("100.00"), MedioPago.PLIN, hoy);

        service.anularPago(pago.getId(), "Anulación original válida");
        String motivoOriginal = pago.getMotivoAnulacion();

        MensualidadService.ResultadoAnulacion segundo = service.anularPago(
                pago.getId(), "Segundo clic accidental");

        assertTrue(segundo.yaAnulado());
        assertEquals(motivoOriginal, pago.getMotivoAnulacion());
    }

    @Test
    void anularPagoRechazaPagosDeMatriculaOExamenYMotivoCorto() {
        Alumno alumno = crearAlumno(1L, "Rojas", "Mateo", hoy.minusMonths(1), EstadoAlumno.ACTIVO);
        Pago pagoMatricula = new Pago();
        pagoMatricula.setId(50L);
        pagoMatricula.setAlumno(alumno);
        pagoMatricula.setTipoPago(TipoPago.MATRICULA);
        pagoMatricula.setMonto(new BigDecimal("30.00"));
        pagoMatricula.setMedioPago(MedioPago.EFECTIVO);
        pagoMatricula.setFechaPago(hoy.atStartOfDay());
        pagoMatricula.setEstado(EstadoPago.REGISTRADO);
        pagos.agregar(pagoMatricula);

        assertThrows(IllegalArgumentException.class,
                () -> service.anularPago(50L, "Intento indebido de matrícula"));

        assertThrows(IllegalArgumentException.class,
                () -> service.anularPago(50L, "abc"));
    }

    @Test
    void eliminarMensualidadPermiteCuotaSinPagosYBloquearSiTieneHistorial() {
        Alumno alumno = crearAlumno(1L, "Vega", "Sofía", hoy.minusMonths(2), EstadoAlumno.ACTIVO);
        crearMensualidad(20L, alumno, hoy.getYear(), hoy.getMonthValue(),
                hoy.plusDays(5), EstadoMensualidad.PENDIENTE);

        service.eliminarMensualidad(20L);
        assertTrue(mensualidades.findById(20L).isEmpty());

        crearMensualidad(21L, alumno, hoy.getYear(), hoy.getMonthValue(),
                hoy.plusDays(5), EstadoMensualidad.PENDIENTE);
        Pago pago = service.registrarPago(21L, new BigDecimal("100.00"), MedioPago.YAPE, hoy);
        service.anularPago(pago.getId(), "Error en alumno seleccionado");

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service.eliminarMensualidad(21L));
        assertTrue(ex.getMessage().contains("historial"));
        assertTrue(mensualidades.findById(21L).isPresent());
    }

    @Test
    void editarPagoRechazaFechaAnteriorAlIngresoDelAlumno() {
        LocalDate ingreso = hoy.minusDays(10);
        Alumno alumno = crearAlumno(1L, "Lara", "Valeria", ingreso, EstadoAlumno.ACTIVO);
        crearMensualidad(30L, alumno, hoy.getYear(), hoy.getMonthValue(),
                hoy.plusDays(10), EstadoMensualidad.PENDIENTE);
        Pago pago = service.registrarPago(30L, new BigDecimal("100.00"), MedioPago.EFECTIVO, hoy);

        assertThrows(IllegalArgumentException.class,
                () -> service.editarPago(pago.getId(), MedioPago.YAPE, ingreso.minusDays(1)));

        service.editarPago(pago.getId(), MedioPago.TRANSFERENCIA, ingreso);
        assertEquals(MedioPago.TRANSFERENCIA, pago.getMedioPago());
        assertEquals(ingreso, pago.getFechaPago().toLocalDate());
    }

    @Test
    void politicaAnularSoloAdminRestringeRecepcion() {
        MensualidadService soloAdmin = new MensualidadService(
                mensualidades, pagos, matriculas, tarifas, true);
        Alumno alumno = crearAlumno(1L, "Cruz", "Andrea", hoy.minusMonths(1), EstadoAlumno.ACTIVO);
        crearMensualidad(40L, alumno, hoy.getYear(), hoy.getMonthValue(),
                hoy.plusDays(5), EstadoMensualidad.PENDIENTE);

        autenticar("recepcion", "ROLE_RECEPCION");
        assertFalse(soloAdmin.puedeAnularOEliminar());
        assertThrows(IllegalStateException.class, () -> soloAdmin.eliminarMensualidad(40L));

        autenticar("admin", "ROLE_ADMINISTRADOR");
        assertTrue(soloAdmin.puedeAnularOEliminar());
        soloAdmin.eliminarMensualidad(40L);
        assertTrue(mensualidades.findById(40L).isEmpty());
    }

    @Test
    void generacionMensualEsIdempotenteYUsaTarifaVigenteYUltimoDiaDelMes() {
        Alumno activo1 = crearAlumno(1L, "Arias", "Juan", hoy.minusMonths(3), EstadoAlumno.ACTIVO);
        Alumno activo2 = crearAlumno(2L, "Benítez", "Rosa", hoy.minusMonths(2), EstadoAlumno.ACTIVO);
        Alumno retirado = crearAlumno(3L, "Campos", "Hugo", hoy.minusMonths(4), EstadoAlumno.RETIRADO);

        matricular(activo1, EstadoMatricula.ACTIVA);
        matricular(activo1, EstadoMatricula.ACTIVA); // Dos matrículas activas -> solo 1 cuota
        matricular(activo2, EstadoMatricula.ACTIVA);
        matricular(retirado, EstadoMatricula.ACTIVA); // Alumno retirado -> excluido

        YearMonth periodo = YearMonth.of(hoy.getYear(), hoy.getMonthValue());
        int primeraVez = service.generarMensualidadesDelMes(periodo);
        int segundaVez = service.generarMensualidadesDelMes(periodo);

        assertEquals(2, primeraVez);
        assertEquals(0, segundaVez);
        assertEquals(2, mensualidades.count());

        Mensualidad cuota = mensualidades.findByAlumno_IdAndAnioAndMes(
                1L, periodo.getYear(), periodo.getMonthValue()).orElseThrow();
        assertEquals(new BigDecimal("100.00"), cuota.getMonto());
        assertEquals(periodo.atEndOfMonth(), cuota.getFechaVencimiento());
        assertEquals(EstadoMensualidad.PENDIENTE, cuota.getEstado());
    }

    @Test
    void periodoInvalidoLanzaExcepcionYResumenYBusquedaFuncionanConTodosLosMeses() {
        assertThrows(IllegalArgumentException.class, () -> service.obtenerResumen(2026, 13));
        assertThrows(IllegalArgumentException.class, () -> service.listarMensualidades(1800, 5));

        Alumno a1 = crearAlumno(1L, "Zevallos", "Marco", hoy.minusMonths(5), EstadoAlumno.ACTIVO);
        Alumno a2 = crearAlumno(2L, "Paredes", "Lucía", hoy.minusMonths(5), EstadoAlumno.ACTIVO);

        crearMensualidad(101L, a1, 2026, 3, LocalDate.of(2026, 3, 31), EstadoMensualidad.VENCIDA);
        crearMensualidad(102L, a2, 2026, 4, LocalDate.of(2026, 4, 30), EstadoMensualidad.PENDIENTE);
        crearMensualidad(103L, a2, 2026, 3, LocalDate.of(2026, 3, 31), EstadoMensualidad.PAGADA);

        ResumenMensualidadesDTO resumenAnual = service.obtenerResumen(2026, 0);
        assertEquals(1, resumenAnual.pagadas());
        assertEquals(2, resumenAnual.pendientes());
        assertEquals(1, resumenAnual.vencidas());
        assertEquals(new BigDecimal("100.00"), resumenAnual.totalCobrado());
        assertEquals(new BigDecimal("200.00"), resumenAnual.totalPorCobrar());

        Page<Mensualidad> buscado = service.listarPendientesPaginado(2026, 0, "zevallos", 0, 25);
        assertEquals(1, buscado.getTotalElements());
        assertEquals(101L, buscado.getContent().getFirst().getId());
    }

    @Test
    void historialDePagosAnuladosSoloEsAccesibleParaAdministrador() {
        Alumno alumno = crearAlumno(1L, "Mendoza", "Elena", hoy.minusMonths(1), EstadoAlumno.ACTIVO);
        crearMensualidad(70L, alumno, hoy.getYear(), hoy.getMonthValue(),
                hoy.plusDays(5), EstadoMensualidad.PENDIENTE);
        Pago pago = service.registrarPago(70L, new BigDecimal("100.00"), MedioPago.YAPE, hoy);
        service.anularPago(pago.getId(), "Error en comprobante");

        autenticar("recepcion", "ROLE_RECEPCION");
        assertThrows(IllegalStateException.class,
                () -> service.listarPagosPaginado(hoy.getYear(), hoy.getMonthValue(), "", EstadoPago.ANULADO, 0, 25));

        autenticar("admin", "ROLE_ADMINISTRADOR");
        Page<Pago> anulados = service.listarPagosPaginado(
                hoy.getYear(), hoy.getMonthValue(), "", EstadoPago.ANULADO, 0, 25);
        assertEquals(1, anulados.getTotalElements());
    }

    @Test
    void auditoriaSoloSeEmiteTrasConfirmarTransaccion() {
        Alumno alumno = crearAlumno(1L, "Flores", "Carlos", hoy.minusMonths(1), EstadoAlumno.ACTIVO);
        crearMensualidad(60L, alumno, hoy.getYear(), hoy.getMonthValue(),
                hoy.plusDays(5), EstadoMensualidad.PENDIENTE);

        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.initSynchronization();

        Pago pago = service.registrarPago(60L, new BigDecimal("100.00"), MedioPago.EFECTIVO, hoy);
        assertTrue(captura.list.isEmpty());

        TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);

        assertEquals(1, captura.list.size());
        assertEquals(Level.INFO, captura.list.getFirst().getLevel());
        assertTrue(captura.list.getFirst().getFormattedMessage().contains("PAGO_REGISTRADO"));
        assertTrue(captura.list.getFirst().getFormattedMessage().contains("pago=" + pago.getId()));
    }

    private void autenticar(String usuario, String rol) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        usuario, "", List.of(new SimpleGrantedAuthority(rol))));
    }

    private Alumno crearAlumno(Long id, String apellidos, String nombres,
            LocalDate fechaIngreso, EstadoAlumno estado) {
        Persona persona = new Persona();
        persona.setId(id);
        persona.setDni(String.format("%08d", id));
        persona.setApellidos(apellidos);
        persona.setNombres(nombres);

        Alumno alumno = new Alumno();
        alumno.setId(id);
        alumno.setPersona(persona);
        alumno.setFechaIngreso(fechaIngreso);
        alumno.setEstado(estado);
        return alumno;
    }

    private void matricular(Alumno alumno, EstadoMatricula estado) {
        Matricula m = new Matricula();
        m.setAlumno(alumno);
        m.setEstado(estado);
        m.setFechaMatricula(hoy.minusMonths(1));
        matriculas.agregar(m);
    }

    private Mensualidad crearMensualidad(
            Long id, Alumno alumno, int anio, int mes, LocalDate vencimiento, EstadoMensualidad estado) {
        Mensualidad m = new Mensualidad();
        m.setId(id);
        m.setAlumno(alumno);
        m.setAnio(anio);
        m.setMes(mes);
        m.setMonto(new BigDecimal("100.00"));
        m.setFechaVencimiento(vencimiento);
        m.setEstado(estado);
        mensualidades.agregar(m);
        return m;
    }
}