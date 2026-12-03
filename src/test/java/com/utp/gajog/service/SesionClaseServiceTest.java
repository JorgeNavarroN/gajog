package com.utp.gajog.service;

import com.utp.gajog.dto.OpcionClaseDTO;
import com.utp.gajog.dto.OpcionFechaSesionDTO;
import com.utp.gajog.enums.DiaSemana;
import com.utp.gajog.enums.EstadoSesionClase;
import com.utp.gajog.enums.RolUsuario;
import com.utp.gajog.model.Categoria;
import com.utp.gajog.model.Grupo;
import com.utp.gajog.model.Horario;
import com.utp.gajog.model.Instructor;
import com.utp.gajog.model.Persona;
import com.utp.gajog.model.Usuario;
import com.utp.gajog.support.RepositoriosMensualidadAsistencia;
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

class SesionClaseServiceTest {

    private static final ZoneId ZONA = ZoneId.of("America/Lima");

    private RepositoriosMensualidadAsistencia.HorariosModulo horarios;
    private RepositoriosMensualidadAsistencia.SesionesModulo sesiones;
    private RepositoriosMensualidadAsistencia.AsistenciasModulo asistencias;
    private RepositoriosMensualidadAsistencia.UsuariosModulo usuarios;
    private RepositoriosMensualidadAsistencia.InstructoresModulo instructores;
    private SesionClaseService service;
    private LocalDate hoy;

    @BeforeEach
    void preparar() {
        horarios = new RepositoriosMensualidadAsistencia.HorariosModulo();
        sesiones = new RepositoriosMensualidadAsistencia.SesionesModulo();
        asistencias = new RepositoriosMensualidadAsistencia.AsistenciasModulo();
        usuarios = new RepositoriosMensualidadAsistencia.UsuariosModulo();
        instructores = new RepositoriosMensualidadAsistencia.InstructoresModulo();
        service = new SesionClaseService(
                horarios, sesiones, asistencias, usuarios, instructores, 30, 7, false);
        hoy = LocalDate.now(ZONA);
        autenticar("admin", "ROLE_ADMINISTRADOR");
    }

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void fechasGeneradasCoincidenConDiasDelHorarioNuncaFuturasYOrdenDescendente() {
        Instructor inst = crearInstructor(1L, "99000010", "Carlos", "Ríos");
        Grupo grupo = crearGrupo(10L, "Infantil A", "Infantil", inst, true);

        // Dos horarios en el mismo día (hoy) y uno otro día: ambos deben aparecer en el desplegable.
        DiaSemana diaHoy = convertirADiaSemana(hoy.getDayOfWeek());
        agregarHorario(100L, grupo, diaHoy, LocalTime.of(16, 0), LocalTime.of(17, 0));
        agregarHorario(101L, grupo, diaHoy, LocalTime.of(18, 0), LocalTime.of(19, 30));

        List<OpcionFechaSesionDTO> fechas = service.listarFechasDisponibles(10L);

        assertFalse(fechas.isEmpty());
        assertEquals(0, sesiones.count(), "Consultar fechas nunca debe crear sesiones en BD.");

        // Primera fecha es hoy, con dos opciones distintas para el mismo día.
        assertEquals(hoy, fechas.get(0).fecha());
        assertEquals(hoy, fechas.get(1).fecha());
        assertNotEquals(fechas.get(0).horarioId(), fechas.get(1).horarioId());

        for (int i = 0; i < fechas.size(); i++) {
            OpcionFechaSesionDTO opcion = fechas.get(i);
            assertFalse(opcion.fecha().isAfter(hoy), "No debe generar fechas futuras.");
            assertEquals(hoy.getDayOfWeek(), opcion.fecha().getDayOfWeek());
            if (i > 0) {
                assertFalse(opcion.fecha().isAfter(fechas.get(i - 1).fecha()), "Debe estar en orden descendente.");
            }
        }
    }

    @Test
    void rechazaFechaFuturaYFechaQueNoCorrespondeAlDiaDelHorario() {
        Instructor inst = crearInstructor(1L, "99000011", "Carlos", "Ríos");
        Grupo grupo = crearGrupo(10L, "Juvenil A", "Juvenil", inst, true);
        DiaSemana diaHoy = convertirADiaSemana(hoy.getDayOfWeek());
        Horario horario = agregarHorario(200L, grupo, diaHoy, LocalTime.of(17, 0), LocalTime.of(18, 0));

        String claveFutura = SesionClaseService.construirClave(horario.getId(), hoy.plusDays(7));
        assertThrows(IllegalArgumentException.class,
                () -> service.validarSeleccion(10L, claveFutura, false));

        String claveOtroDia = SesionClaseService.construirClave(horario.getId(), hoy.minusDays(1));
        assertThrows(IllegalArgumentException.class,
                () -> service.validarSeleccion(10L, claveOtroDia, false));
    }

    @Test
    void cancelarSesionBloqueaLaFechaYEsIdempotente() {
        Instructor inst = crearInstructor(1L, "99000012", "Carlos", "Ríos");
        Grupo grupo = crearGrupo(10L, "Adultos", "Adultos", inst, true);
        Horario horario = agregarHorario(
                300L, grupo, convertirADiaSemana(hoy.getDayOfWeek()), LocalTime.of(19, 0), LocalTime.of(20, 0));

        String clave = SesionClaseService.construirClave(horario.getId(), hoy);
        SesionClaseService.ResultadoCancelacion primero = service.cancelarSesion(
                10L, clave, "Feriado nacional programado");
        assertFalse(primero.yaCancelada());
        assertEquals(EstadoSesionClase.CANCELADA, sesiones.findById(primero.sesionId()).orElseThrow().getEstado());

        // Segundo intento es idempotente.
        SesionClaseService.ResultadoCancelacion segundo = service.cancelarSesion(
                10L, clave, "Feriado nacional programado");
        assertTrue(segundo.yaCancelada());

        // La opción en el desplegable figura como cancelada y deshabilitada.
        OpcionFechaSesionDTO opcionHoy = service.listarFechasDisponibles(10L).getFirst();
        assertTrue(opcionHoy.cancelada());
        assertTrue(opcionHoy.etiqueta().endsWith("· cancelada"));
    }

    @Test
    void instructorConPerfilSoloVeYAccedeASusPropiosGruposYRespetaVentanaDeEdicion() {
        Instructor inst1 = crearInstructor(1L, "88000001", "Pedro", "Gómez");
        Instructor inst2 = crearInstructor(2L, "88000002", "Mario", "Salas");

        usuarios.agregar(new Usuario(inst1.getPersona(), "inst_pedro", "hash", RolUsuario.INSTRUCTOR));

        Grupo grupoPropio = crearGrupo(10L, "Infantil A", "Infantil", inst1, true);
        Grupo grupoAjeno = crearGrupo(20L, "Adultos B", "Adultos", inst2, true);
        DiaSemana diaHoy = convertirADiaSemana(hoy.getDayOfWeek());
        agregarHorario(100L, grupoPropio, diaHoy, LocalTime.of(16, 0), LocalTime.of(17, 0));
        Horario horarioAjeno = agregarHorario(200L, grupoAjeno, diaHoy, LocalTime.of(19, 0), LocalTime.of(20, 0));

        autenticar("inst_pedro", "ROLE_INSTRUCTOR");

        List<OpcionClaseDTO> clasesVisibles = service.listarClasesDisponibles();
        assertEquals(1, clasesVisibles.size());
        assertEquals(10L, clasesVisibles.getFirst().grupoId());

        // No puede acceder a un grupo de otro instructor.
        String claveAjena = SesionClaseService.construirClave(horarioAjeno.getId(), hoy);
        assertThrows(IllegalStateException.class,
                () -> service.validarSeleccion(20L, claveAjena, true));

        // Ventana de edición: 7 días para instructor, sin límite para admin.
        assertTrue(service.puedeEditarFecha(hoy.minusDays(7)));
        assertFalse(service.puedeEditarFecha(hoy.minusDays(8)));

        autenticar("admin", "ROLE_ADMINISTRADOR");
        assertTrue(service.puedeEditarFecha(hoy.minusDays(25)));
    }

    private void autenticar(String usuario, String rol) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        usuario, "", List.of(new SimpleGrantedAuthority(rol))));
    }

    private Instructor crearInstructor(Long id, String dni, String nombres, String apellidos) {
        Persona p = new Persona();
        p.setId(id);
        p.setDni(dni);
        p.setNombres(nombres);
        p.setApellidos(apellidos);

        Instructor i = new Instructor();
        i.setId(id);
        i.setPersona(p);
        instructores.agregar(i);
        return i;
    }

    private Grupo crearGrupo(Long id, String nombre, String nombreCat, Instructor inst, boolean activo) {
        Categoria cat = new Categoria();
        cat.setId(id);
        cat.setNombre(nombreCat);
        cat.setActivo(true);

        Grupo g = new Grupo();
        g.setId(id);
        g.setNombre(nombre);
        g.setCategoria(cat);
        g.setInstructor(inst);
        g.setCupoMaximo(20);
        g.setActivo(activo);
        return g;
    }

    private Horario agregarHorario(Long id, Grupo grupo, DiaSemana dia, LocalTime inicio, LocalTime fin) {
        Horario h = new Horario();
        h.setId(id);
        h.setGrupo(grupo);
        h.setDiaSemana(dia);
        h.setHoraInicio(inicio);
        h.setHoraFin(fin);
        horarios.agregar(h);
        return h;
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