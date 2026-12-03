package com.utp.gajog.controller;

import com.utp.gajog.enums.DiaSemana;
import com.utp.gajog.enums.EstadoAlumno;
import com.utp.gajog.enums.EstadoMatricula;
import com.utp.gajog.enums.EstadoMensualidad;
import com.utp.gajog.enums.MedioPago;
import com.utp.gajog.enums.TipoPago;
import com.utp.gajog.model.Alumno;
import com.utp.gajog.model.Categoria;
import com.utp.gajog.model.Grupo;
import com.utp.gajog.model.Horario;
import com.utp.gajog.model.Instructor;
import com.utp.gajog.model.Matricula;
import com.utp.gajog.model.Mensualidad;
import com.utp.gajog.model.Pago;
import com.utp.gajog.model.Persona;
import com.utp.gajog.model.Tarifa;
import com.utp.gajog.service.AsistenciaService;
import com.utp.gajog.service.MensualidadService;
import com.utp.gajog.service.SesionClaseService;
import com.utp.gajog.support.RepositoriosMensualidadAsistencia;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.StaticWebApplicationContext;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import org.springframework.web.servlet.support.RequestContext;
import org.springframework.web.servlet.view.AbstractTemplateView;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.context.webmvc.SpringWebMvcThymeleafRequestContext;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.spring6.naming.SpringContextVariableNames;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pruebas de renderizado Thymeleaf para las plantillas de Mensualidades y Asistencia.
 * Detecta errores de expresiones SpEL, nombres de atributos o reglas por rol antes del despliegue.
 */
class MensualidadAsistenciaPlantillasTest {

    private static final ZoneId ZONA = ZoneId.of("America/Lima");

    @AfterEach
    void limpiarSeguridad() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void renderizaMensualidadesYEdicionDePagoConFiltrosYModales() throws Exception {
        LocalDate hoy = LocalDate.now(ZONA);
        var mensualidades = new RepositoriosMensualidadAsistencia.Mensualidades();
        var pagos = new RepositoriosMensualidadAsistencia.PagosMensualidad();
        var matriculas = new RepositoriosMensualidadAsistencia.MatriculasModulo();
        var tarifas = new RepositoriosMensualidadAsistencia.TarifasModulo();

        Tarifa t = new Tarifa();
        t.setId(1L);
        t.setTipoPago(TipoPago.MENSUALIDAD);
        t.setMonto(new BigDecimal("100.00"));
        t.setFechaInicio(hoy.minusMonths(2));
        t.setActivo(true);
        tarifas.agregar(t);

        Alumno a1 = crearAlumno(1L, "Quispe", "Ana", "71111111", hoy.minusMonths(2));
        Alumno a2 = crearAlumno(2L, "Rojas", "Bruno", "72222222", hoy.minusMonths(2));

        Mensualidad vencida = new Mensualidad();
        vencida.setId(10L);
        vencida.setAlumno(a1);
        vencida.setAnio(hoy.getYear());
        vencida.setMes(hoy.getMonthValue());
        vencida.setMonto(new BigDecimal("100.00"));
        vencida.setFechaVencimiento(hoy.minusDays(4));
        vencida.setEstado(EstadoMensualidad.VENCIDA);
        mensualidades.agregar(vencida);

        Mensualidad pagada = new Mensualidad();
        pagada.setId(11L);
        pagada.setAlumno(a2);
        pagada.setAnio(hoy.getYear());
        pagada.setMes(hoy.getMonthValue());
        pagada.setMonto(new BigDecimal("100.00"));
        pagada.setFechaVencimiento(hoy.plusDays(10));
        pagada.setEstado(EstadoMensualidad.PENDIENTE);
        mensualidades.agregar(pagada);

        autenticar("admin", "ROLE_ADMINISTRADOR");
        MensualidadService service = new MensualidadService(mensualidades, pagos, matriculas, tarifas, false);
        Pago pagoRegistrado = service.registrarPago(11L, new BigDecimal("100.00"), MedioPago.YAPE, hoy);
        MensualidadWebController controller = new MensualidadWebController(service, 25);

        // 1. Vista Pendientes (con selector de año, badge Vencida y modal de generación)
        ExtendedModelMap modeloPendientes = new ExtendedModelMap();
        String vista1 = controller.mostrar(
                String.valueOf(hoy.getYear()), String.valueOf(hoy.getMonthValue()),
                "PENDIENTES", "", "1", false, false, null, modeloPendientes);
        assertEquals("mensualidades", vista1);

        String htmlPendientes = renderizar("mensualidades", modeloPendientes, "ADMINISTRADOR");
        assertTrue(htmlPendientes.contains("<select id=\"anio\" name=\"anio\">"));
        assertTrue(htmlPendientes.contains("Vencida · 4 días de atraso"));
        assertTrue(htmlPendientes.contains("Generar cuotas del mes"));
        assertTrue(htmlPendientes.contains("Quispe, Ana"));

        // 2. Vista Pagadas (con medio legible, Editar y Anular)
        ExtendedModelMap modeloPagadas = new ExtendedModelMap();
        controller.mostrar(
                String.valueOf(hoy.getYear()), String.valueOf(hoy.getMonthValue()),
                "PAGADAS", "", "1", false, false, null, modeloPagadas);
        String htmlPagadas = renderizar("mensualidades", modeloPagadas, "ADMINISTRADOR");
        assertTrue(htmlPagadas.contains("Rojas, Bruno"));
        assertTrue(htmlPagadas.contains("Yape"));
        assertTrue(htmlPagadas.contains("Ver anulados"));
        assertTrue(htmlPagadas.contains("Confirmar anulación"));

        // 3. Vista Editar pago (con nombre de mes legible y conservación de filtros)
        ExtendedModelMap modeloEditar = new ExtendedModelMap();
        String vistaEditar = controller.mostrarEdicion(
                pagoRegistrado.getId(), String.valueOf(hoy.getYear()), String.valueOf(hoy.getMonthValue()),
                "PAGADAS", "rojas", "1", modeloEditar, new RedirectAttributesModelMap());
        assertEquals("mensualidades/editar-pago", vistaEditar);

        String htmlEditar = renderizar("mensualidades/editar-pago", modeloEditar, "RECEPCION");
        assertTrue(htmlEditar.contains("Rojas, Bruno"));
        assertTrue(htmlEditar.contains("Guardar cambios"));
        assertFalse(htmlEditar.contains(hoy.getMonthValue() + "/" + hoy.getYear()));
    }

    @Test
    void renderizaAsistenciaConInsigniasYRestriccionDeBotonCobroPorRol() throws Exception {
        LocalDate hoy = LocalDate.now(ZONA);
        var horarios = new RepositoriosMensualidadAsistencia.HorariosModulo();
        var sesiones = new RepositoriosMensualidadAsistencia.SesionesModulo();
        var asistencias = new RepositoriosMensualidadAsistencia.AsistenciasModulo();
        var matriculas = new RepositoriosMensualidadAsistencia.MatriculasModulo();
        var mensualidades = new RepositoriosMensualidadAsistencia.Mensualidades();
        var usuarios = new RepositoriosMensualidadAsistencia.UsuariosModulo();
        var instructores = new RepositoriosMensualidadAsistencia.InstructoresModulo();

        Persona pInst = new Persona();
        pInst.setId(50L);
        pInst.setDni("99000050");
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

        Grupo grupo = new Grupo();
        grupo.setId(10L);
        grupo.setNombre("Infantil A");
        grupo.setCategoria(cat);
        grupo.setInstructor(inst);
        grupo.setCupoMaximo(20);
        grupo.setActivo(true);

        Horario horario = new Horario();
        horario.setId(100L);
        horario.setGrupo(grupo);
        horario.setDiaSemana(convertirADiaSemana(hoy.getDayOfWeek()));
        horario.setHoraInicio(LocalTime.of(16, 0));
        horario.setHoraFin(LocalTime.of(17, 0));
        horarios.agregar(horario);

        Alumno alumno = crearAlumno(1L, "Paredes", "Mateo", "73333333", hoy.minusMonths(2));
        Matricula mat = new Matricula();
        mat.setId(1L);
        mat.setAlumno(alumno);
        mat.setGrupo(grupo);
        mat.setFechaMatricula(hoy.minusDays(10));
        mat.setEstado(EstadoMatricula.ACTIVA);
        matriculas.agregar(mat);

        Mensualidad cuota = new Mensualidad();
        cuota.setId(25L);
        cuota.setAlumno(alumno);
        cuota.setAnio(hoy.getYear());
        cuota.setMes(hoy.getMonthValue());
        cuota.setMonto(new BigDecimal("100.00"));
        cuota.setFechaVencimiento(hoy.plusDays(5));
        cuota.setEstado(EstadoMensualidad.PENDIENTE);
        mensualidades.agregar(cuota);

        SesionClaseService sesionService = new SesionClaseService(
                horarios, sesiones, asistencias, usuarios, instructores, 30, 7, false);
        AsistenciaService asistenciaService = new AsistenciaService(
                sesiones, sesionService, matriculas, asistencias, asistencias, mensualidades, false);
        AsistenciaWebController controller = new AsistenciaWebController(asistenciaService, sesionService);

        String clave = SesionClaseService.construirClave(100L, hoy);

        // Render para ADMINISTRADOR: debe ver insignia y botón "Registrar pago"
        autenticar("admin", "ROLE_ADMINISTRADOR");
        ExtendedModelMap modeloAdmin = new ExtendedModelMap();
        assertEquals("asistencias/pantalla", controller.mostrarInicio("10", clave, modeloAdmin));
        String htmlAdmin = renderizar("asistencias/pantalla", modeloAdmin, "ADMINISTRADOR");
        assertTrue(htmlAdmin.contains("Paredes, Mateo"));
        assertTrue(htmlAdmin.contains("Mensualidad pendiente"));
        assertTrue(htmlAdmin.contains("Registrar pago"));
        assertTrue(htmlAdmin.contains("registrar=25"));
        assertTrue(htmlAdmin.contains("Marcar todos presentes"));

        // Render para INSTRUCTOR: ve la insignia pero NO el botón "Registrar pago"
        autenticar("instructor", "ROLE_INSTRUCTOR");
        ExtendedModelMap modeloInst = new ExtendedModelMap();
        assertEquals("asistencias/pantalla", controller.mostrarInicio("10", clave, modeloInst));
        String htmlInst = renderizar("asistencias/pantalla", modeloInst, "INSTRUCTOR");
        assertTrue(htmlInst.contains("Paredes, Mateo"));
        assertTrue(htmlInst.contains("Mensualidad pendiente"));
        assertFalse(htmlInst.contains("Registrar pago"));
    }

    private String renderizar(String plantilla, ExtendedModelMap modelo, String rol) throws Exception {
        MockServletContext servlet = new MockServletContext();
        StaticWebApplicationContext beans = new StaticWebApplicationContext();
        beans.setServletContext(servlet);
        beans.refresh();
        servlet.setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, beans);

        MockHttpServletRequest request = new MockHttpServletRequest(servlet);
        request.setContextPath("");
        modelo.forEach(request::setAttribute);
        MockHttpServletResponse response = new MockHttpServletResponse();

        RequestContext requestContext = new RequestContext(request, response, servlet, modelo);
        SpringWebMvcThymeleafRequestContext thymeleafRequestContext =
                new SpringWebMvcThymeleafRequestContext(requestContext, request);
        request.setAttribute(AbstractTemplateView.SPRING_MACRO_REQUEST_CONTEXT_ATTRIBUTE, requestContext);

        var exchange = JakartaServletWebApplication.buildApplication(servlet).buildExchange(request, response);
        WebContext context = new WebContext(exchange, Locale.forLanguageTag("es-PE"), modelo);
        context.setVariable("rolActual", rol);
        context.setVariable("usuarioActual", "usuario_test");
        context.setVariable(SpringContextVariableNames.SPRING_REQUEST_CONTEXT, requestContext);
        context.setVariable(SpringContextVariableNames.THYMELEAF_REQUEST_CONTEXT, thymeleafRequestContext);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(beans, new DefaultFormattingConversionService()));

        try {
            ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
            resolver.setPrefix("templates/");
            resolver.setSuffix(".html");
            resolver.setCharacterEncoding("UTF-8");
            SpringTemplateEngine engine = new SpringTemplateEngine();
            engine.setTemplateResolver(resolver);
            return engine.process(plantilla, context);
        } finally {
            beans.close();
        }
    }

    private void autenticar(String usuario, String rol) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        usuario, "", List.of(new SimpleGrantedAuthority(rol))));
    }

    private Alumno crearAlumno(Long id, String apellidos, String nombres, String dni, LocalDate ingreso) {
        Persona p = new Persona();
        p.setId(id);
        p.setDni(dni);
        p.setApellidos(apellidos);
        p.setNombres(nombres);

        Alumno a = new Alumno();
        a.setId(id);
        a.setPersona(p);
        a.setFechaIngreso(ingreso);
        a.setEstado(EstadoAlumno.ACTIVO);
        return a;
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