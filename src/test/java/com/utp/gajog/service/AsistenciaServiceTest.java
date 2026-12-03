package com.utp.gajog.service;

import com.utp.gajog.dto.AsistenciaForm;
import com.utp.gajog.enums.DiaSemana;
import com.utp.gajog.enums.EstadoAlumno;
import com.utp.gajog.enums.EstadoAsistencia;
import com.utp.gajog.enums.EstadoMatricula;
import com.utp.gajog.enums.EstadoMensualidad;
import com.utp.gajog.enums.EstadoSesionClase;
import com.utp.gajog.model.Alumno;
import com.utp.gajog.model.Categoria;
import com.utp.gajog.model.Grupo;
import com.utp.gajog.model.Horario;
import com.utp.gajog.model.Instructor;
import com.utp.gajog.model.Matricula;
import com.utp.gajog.model.Mensualidad;
import com.utp.gajog.model.Persona;
import com.utp.gajog.model.SesionClase;
import com.utp.gajog.support.RepositoriosMensualidadAsistencia;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.*;

class AsistenciaServiceTest {

    private static final ZoneId ZONA = ZoneId.of("America/Lima");

    private RepositoriosMensualidadAsistencia.HorariosModulo horarios;
    private RepositoriosMensualidadAsistencia.SesionesModulo sesiones;
    private RepositoriosMensualidadAsistencia.AsistenciasModulo asistencias;
    private RepositoriosMensualidadAsistencia.MatriculasModulo matriculas;
    private RepositoriosMensualidadAsistencia.Mensualidades mensualidades;
    private RepositoriosMensualidadAsistencia.UsuariosModulo usuarios;
    private RepositoriosMensualidadAsistencia.InstructoresModulo instructores;

    private SesionClaseService sesionClaseService;
    private AsistenciaService asistenciaService;
    private LocalDate hoy;
    private Grupo grupo;
    private Horario horarioHoy;

    @BeforeEach
    void preparar() {
        horarios = new RepositoriosMensualidadAsistencia.HorariosModulo();
        sesiones = new RepositoriosMensualidadAsistencia.SesionesModulo();
        asistencias = new RepositoriosMensualidadAsistencia.AsistenciasModulo();
        matriculas = new RepositoriosMensualidadAsistencia.MatriculasModulo();
        mensualidades = new RepositoriosMensualidadAsistencia.Mensualidades();
        usuarios = new RepositoriosMensualidadAsistencia.UsuariosModulo();
        instructores = new RepositoriosMensualidadAsistencia.InstructoresModulo();

        sesionClaseService = new SesionClaseService(
                horarios, sesiones, asistencias, usuarios, instructores, 30, 7, false);
        asistenciaService = new AsistenciaService(
                sesiones, sesionClaseService, matriculas, asistencias, asistencias, mensualidades, false);

        hoy = LocalDate.now(ZONA);
        autenticar("admin", "ROLE_ADMINISTRADOR");

        Persona pInst = new Persona();
        pInst.setId(99L);
        pInst.setDni("99000099");
        pInst.setNombres("Carlos");
        pInst.setApellidos("Instructor");
        Instructor inst = new Instructor();
        inst.setId(1L);
        inst.setPersona(pInst);
        instructores.agregar(inst);

        Categoria cat = new Categoria();
        cat.setId(1L);
        cat.setNombre("Infantil");
        cat.setActivo(true);

        grupo = new Grupo();
        grupo.setId(10L);
        grupo.setNombre("Infantil A");
        grupo.setCategoria(cat);
        grupo.setInstructor(inst);
        grupo.setCupoMaximo(20);
        grupo.setActivo(true);

        horarioHoy = new Horario();
        horarioHoy.setId(100L);
        horarioHoy.setGrupo(grupo);
        horarioHoy.setDiaSemana(convertirADiaSemana(hoy.getDayOfWeek()));
        horarioHoy.setHoraInicio(LocalTime.of(16, 0));
        horarioHoy.setHoraFin(LocalTime.of(17, 0));
        horarios.agregar(horarioHoy);
    }

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void listaHabilitadosExcluyeInactivosYMatriculadosPosterioresYConservaRetiradosConHistorial() {
        LocalDate fechaClase = hoy.minusDays(7); // Mismo día de semana que hoy

        Alumno activoOk = crearAlumno(1L, "Arias", "Ana", EstadoAlumno.ACTIVO);
        Alumno activoRetiradoDespues = crearAlumno(2L, "Benítez", "Bruno", EstadoAlumno.ACTIVO);
        Alumno inactivo = crearAlumno(3L, "Campos", "César", EstadoAlumno.INACTIVO);
        Alumno matriculadoDespues = crearAlumno(4L, "Díaz", "Diana", EstadoAlumno.ACTIVO);

        matricular(1L, activoOk, fechaClase.minusDays(10), EstadoMatricula.ACTIVA);
        Matricula matRetirado = matricular(2L, activoRetiradoDespues, fechaClase.minusDays(10), EstadoMatricula.ACTIVA);
        matricular(3L, inactivo, fechaClase.minusDays(10), EstadoMatricula.ACTIVA);
        matricular(4L, matriculadoDespues, fechaClase.plusDays(1), EstadoMatricula.ACTIVA);

        // Consultar antes de guardar NO crea sesión en BD.
        AsistenciaForm inicial = asistenciaService.prepararFormularioParaSeleccion(10L, fechaClase, null);
        assertEquals(0, sesiones.count());
        assertEquals(2, inicial.getDetalles().size());
        assertTrue(inicial.getDetalles().stream().anyMatch(d -> d.getAlumnoId().equals(1L)));
        assertTrue(inicial.getDetalles().stream().anyMatch(d -> d.getAlumnoId().equals(2L)));

        // Guarda asistencia por primera vez -> crea la sesión y la deja FINALIZADA.
        inicial.getDetalles().forEach(d -> d.setEstado(EstadoAsistencia.ASISTIO));
        String clave = SesionClaseService.construirClave(horarioHoy.getId(), fechaClase);
        AsistenciaService.ResultadoGuardado res = asistenciaService.guardarPorClaseYFecha(10L, clave, inicial);

        assertEquals(2, res.presentes());
        assertEquals(0, res.ausentes());
        SesionClase sesionGuardada = sesiones.findById(res.sesionId()).orElseThrow();
        assertEquals(EstadoSesionClase.FINALIZADA, sesionGuardada.getEstado());

        // El alumno 2 se retira después de la clase (matrícula CANCELADA y alumno RETIRADO).
        matRetirado.setEstado(EstadoMatricula.CANCELADA);
        activoRetiradoDespues.setEstado(EstadoAlumno.RETIRADO);

        // Corrección H12: al volver a cargar y editar esa sesión pasada, el alumno 2 sigue incluido y editable.
        AsistenciaForm recargado = asistenciaService.prepararFormulario(res.sesionId());
        assertEquals(2, recargado.getDetalles().size());
        AsistenciaForm.Detalle detalleRetirado = recargado.getDetalles().stream()
                .filter(d -> d.getAlumnoId().equals(2L))
                .findFirst()
                .orElseThrow();
        assertTrue(detalleRetirado.isHistoricoRetirado());

        detalleRetirado.setEstado(EstadoAsistencia.NO_ASISTIO);
        AsistenciaService.ResultadoGuardado editado = asistenciaService.guardar(res.sesionId(), recargado);
        assertEquals(1, editado.presentes());
        assertEquals(1, editado.ausentes());
    }

    @Test
    void rechazaGuardarEnSesionCanceladaOFechaFutura() {
        Alumno alumno = crearAlumno(1L, "Flores", "Elena", EstadoAlumno.ACTIVO);
        matricular(1L, alumno, hoy.minusDays(5), EstadoMatricula.ACTIVA);

        String claveHoy = SesionClaseService.construirClave(horarioHoy.getId(), hoy);
        sesionClaseService.cancelarSesion(10L, claveHoy, "Feriado local de academia");

        AsistenciaForm form = new AsistenciaForm();
        AsistenciaForm.Detalle d = new AsistenciaForm.Detalle();
        d.setAlumnoId(1L);
        d.setEstado(EstadoAsistencia.ASISTIO);
        form.getDetalles().add(d);

        assertThrows(IllegalStateException.class,
                () -> asistenciaService.guardarPorClaseYFecha(10L, claveHoy, form));

        String claveFutura = SesionClaseService.construirClave(horarioHoy.getId(), hoy.plusDays(7));
        assertThrows(IllegalArgumentException.class,
                () -> asistenciaService.guardarPorClaseYFecha(10L, claveFutura, form));
    }

    @Test
    void cargaInsigniasMensualidadEnLoteYRespetaPoliticaDeBloqueoPorDeuda() {
        Alumno alDia = crearAlumno(1L, "Alvarez", "Sofía", EstadoAlumno.ACTIVO);
        Alumno pendiente = crearAlumno(2L, "Becerra", "Mateo", EstadoAlumno.ACTIVO);
        Alumno sinCuota = crearAlumno(3L, "Castro", "Luis", EstadoAlumno.ACTIVO);

        matricular(1L, alDia, hoy.minusDays(15), EstadoMatricula.ACTIVA);
        matricular(2L, pendiente, hoy.minusDays(15), EstadoMatricula.ACTIVA);
        matricular(3L, sinCuota, hoy.minusDays(15), EstadoMatricula.ACTIVA);

        crearMensualidad(10L, alDia, EstadoMensualidad.PAGADA);
        crearMensualidad(11L, pendiente, EstadoMensualidad.VENCIDA);

        // Por defecto (exigirMensualidadPagada=false): muestra insignias y no bloquea a nadie.
        AsistenciaForm abierto = asistenciaService.prepararFormularioParaSeleccion(10L, hoy, null);
        assertEquals(3, abierto.getDetalles().size());
        assertTrue(abierto.getDetalles().stream().noneMatch(AsistenciaForm.Detalle::isBloqueadoPorDeuda));
        assertEquals("PAGADA", abierto.getDetalles().get(0).getEstadoMensualidad());
        assertEquals("VENCIDA", abierto.getDetalles().get(1).getEstadoMensualidad());
        assertEquals(AsistenciaService.ESTADO_CUOTA_SIN_GENERAR, abierto.getDetalles().get(2).getEstadoMensualidad());

        // Con exigirMensualidadPagada=true: bloquea a quienes no tienen mensualidad PAGADA.
        AsistenciaService estricto = new AsistenciaService(
                sesiones, sesionClaseService, matriculas, asistencias, asistencias, mensualidades, true);
        AsistenciaForm restringido = estricto.prepararFormularioParaSeleccion(10L, hoy, null);

        assertFalse(restringido.getDetalles().get(0).isBloqueadoPorDeuda());
        assertEquals(0, restringido.getDetalles().get(0).getIndiceFormulario());
        assertTrue(restringido.getDetalles().get(1).isBloqueadoPorDeuda());
        assertNull(restringido.getDetalles().get(1).getIndiceFormulario());
        assertTrue(restringido.getDetalles().get(2).isBloqueadoPorDeuda());
        assertNull(restringido.getDetalles().get(2).getIndiceFormulario());
    }

    private void autenticar(String usuario, String rol) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        usuario, "", List.of(new SimpleGrantedAuthority(rol))));
    }

    private Alumno crearAlumno(Long id, String apellidos, String nombres, EstadoAlumno estado) {
        Persona p = new Persona();
        p.setId(id);
        p.setDni(String.format("7000000%d", id));
        p.setApellidos(apellidos);
        p.setNombres(nombres);

        Alumno a = new Alumno();
        a.setId(id);
        a.setPersona(p);
        a.setEstado(estado);
        a.setFechaIngreso(hoy.minusMonths(2));
        return a;
    }

    private Matricula matricular(Long id, Alumno alumno, LocalDate fecha, EstadoMatricula estado) {
        Matricula m = new Matricula();
        m.setId(id);
        m.setAlumno(alumno);
        m.setGrupo(grupo);
        m.setFechaMatricula(fecha);
        m.setEstado(estado);
        matriculas.agregar(m);
        return m;
    }

    private void crearMensualidad(Long id, Alumno alumno, EstadoMensualidad estado) {
        Mensualidad m = new Mensualidad();
        m.setId(id);
        m.setAlumno(alumno);
        m.setAnio(hoy.getYear());
        m.setMes(hoy.getMonthValue());
        m.setMonto(new BigDecimal("100.00"));
        m.setFechaVencimiento(hoy.plusDays(5));
        m.setEstado(estado);
        mensualidades.agregar(m);
    }

    private static DiaSemana convertirADiaSemana(DayOfWeek day) {
        return switch (day) {
            case MONDAY -> DiaSemana.LUNES;
            case TUESDAY -> DiaSemana.MARTES;
            case WEDNESDAY -> DiaSemana.MIERCOLES;
            case THURSDAY -> DiaSemana.JUEVES;
            case FRIDAY -> DiaSemana.VIERNES;
            case SATURDAY -> DiaSemana.SABADO;
            case SUNDAY -> DiaSemana.DOMINGO;
        };
    }
}