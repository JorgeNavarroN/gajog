/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.utp.gajog.controller;

import com.utp.gajog.dto.AnularPagoForm;
import com.utp.gajog.dto.PagoMensualidadForm;
import com.utp.gajog.dto.ResumenMensualidadesDTO;
import com.utp.gajog.enums.EstadoMensualidad;
import com.utp.gajog.enums.EstadoPago;
import com.utp.gajog.enums.MedioPago;
import com.utp.gajog.model.Mensualidad;
import com.utp.gajog.model.Pago;
import com.utp.gajog.service.AuditoriaMensualidades;
import com.utp.gajog.service.MensualidadService;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 *
 * @author JOAQUIN
 */
@Controller
@RequestMapping("/mensualidades")
public class MensualidadWebController {

    private static final ZoneId ZONA = ZoneId.of("America/Lima");
    private static final Locale LOCALE_PE = Locale.forLanguageTag("es-PE");
    private static final String ESTADO_PENDIENTES = "PENDIENTES";
    private static final String ESTADO_PAGADAS = "PAGADAS";
    private static final int MES_TODOS = 0;
    private static final int BUSQUEDA_MAX = 100;

    private final MensualidadService mensualidadService;
    private final int tamanoPagina;

    @Autowired
    public MensualidadWebController(
            MensualidadService mensualidadService,
            @Value("${gajog.mensualidades.tamano-pagina:25}") int tamanoPagina) {
        this.mensualidadService = mensualidadService;
        this.tamanoPagina = Math.max(1, tamanoPagina);
    }

    @InitBinder("pagoForm")
    public void configurarFormulario(WebDataBinder binder) {
        binder.setAllowedFields(
                "mensualidadId",
                "monto",
                "medioPago",
                "fechaPago");
    }

    @InitBinder("anularPagoForm")
    public void configurarFormularioAnulacion(WebDataBinder binder) {
        binder.setAllowedFields("motivo");
    }

    /** Evita errores 400/500 cuando llega un identificador no numérico en la URL. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public String parametroInvalido(RedirectAttributes redirectAttributes) {
        AuditoriaMensualidades.rechazar("CONSULTA", null, null, "Parámetro de ruta inválido");
        redirectAttributes.addFlashAttribute(
                "error",
                "El identificador o parámetro indicado no es válido.");
        return "redirect:/mensualidades";
    }

    @GetMapping
    public String mostrar(
            @RequestParam(name = "anio", required = false) String anio,
            @RequestParam(name = "mes", required = false) String mes,
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "pagina", required = false) String pagina,
            @RequestParam(name = "verAnulados", required = false) Boolean verAnulados,
            @RequestParam(name = "nuevo", required = false) Boolean nuevo,
            @RequestParam(name = "registrar", required = false) String registrar,
            Model model) {

        FiltroPeriodo periodo = resolverPeriodo(anio, mes);
        String estadoFiltro = resolverEstado(estado);
        String busqueda = normalizarBusqueda(q);
        int numeroPagina = resolverPagina(pagina);
        boolean mostrarAnulados = Boolean.TRUE.equals(verAnulados)
                && ESTADO_PAGADAS.equals(estadoFiltro)
                && mensualidadService.esAdministrador();

        if (periodo.aviso() != null && !model.containsAttribute("error")) {
            model.addAttribute("error", periodo.aviso());
        }

        PagoMensualidadForm formulario = new PagoMensualidadForm();
        formulario.setFechaPago(LocalDate.now(ZONA));

        boolean abrirModal = Boolean.TRUE.equals(nuevo)
                && ESTADO_PENDIENTES.equals(estadoFiltro);

        // Integración desde Asistencia (?registrar=id): valida que la cuota corresponda al período mostrado.
        Long registrarId = parsearIdOpcional(registrar);
        if (registrarId != null) {
            Optional<Mensualidad> cuotaDestino = mensualidadService
                    .buscarCuotaPendienteEnPeriodo(registrarId, periodo.anio(), periodo.mes());
            if (cuotaDestino.isPresent()) {
                Mensualidad cuota = cuotaDestino.get();
                estadoFiltro = ESTADO_PENDIENTES;
                mostrarAnulados = false;
                formulario.setMensualidadId(cuota.getId());
                formulario.setMonto(cuota.getMonto());
                abrirModal = true;
            }
        }

        model.addAttribute("pagoForm", formulario);
        model.addAttribute("anularPagoForm", new AnularPagoForm());
        model.addAttribute("mostrarFormulario", abrirModal);

        cargarPantalla(model, periodo.anio(), periodo.mes(), estadoFiltro,
                busqueda, numeroPagina, mostrarAnulados, abrirModal);

        return "mensualidades";
    }

    @PostMapping("/pagos")
    public String registrarPago(
            @ModelAttribute("pagoForm") PagoMensualidadForm formulario,
            BindingResult resultado,
            @RequestParam(name = "anio", required = false) String anio,
            @RequestParam(name = "mes", required = false) String mes,
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "pagina", required = false) String pagina,
            Model model,
            RedirectAttributes redirectAttributes) {

        FiltroPeriodo periodo = resolverPeriodo(anio, mes);
        String estadoFiltro = resolverEstado(estado);
        String busqueda = normalizarBusqueda(q);
        int numeroPagina = resolverPagina(pagina);

        if (resultado.hasErrors()) {
            AuditoriaMensualidades.rechazar(
                    "REGISTRAR_PAGO", formulario.getMensualidadId(), null, "Formulario de pago inválido");
            model.addAttribute(
                    "error",
                    "Revisa el monto, la fecha y el medio de pago.");

            return mostrarConError(model, periodo.anio(), periodo.mes(),
                    estadoFiltro, busqueda, numeroPagina);
        }

        try {
            mensualidadService.registrarPago(
                    formulario.getMensualidadId(),
                    formulario.getMonto(),
                    formulario.getMedioPago(),
                    formulario.getFechaPago());

        } catch (IllegalArgumentException | IllegalStateException e) {
            AuditoriaMensualidades.rechazar(
                    "REGISTRAR_PAGO", formulario.getMensualidadId(), null, e.getMessage());
            model.addAttribute("error", e.getMessage());

            return mostrarConError(model, periodo.anio(), periodo.mes(),
                    estadoFiltro, busqueda, numeroPagina);
        } catch (RuntimeException e) {
            AuditoriaMensualidades.error(
                    "REGISTRAR_PAGO", formulario.getMensualidadId(), null, e);
            model.addAttribute(
                    "error",
                    "No se pudo registrar el pago. Verifica el estado de la cuota antes de reintentar.");

            return mostrarConError(model, periodo.anio(), periodo.mes(),
                    estadoFiltro, busqueda, numeroPagina);
        }

        redirectAttributes.addFlashAttribute(
                "exito",
                "Pago registrado correctamente.");

        agregarFiltrosRedirect(redirectAttributes, periodo.anio(), periodo.mes(),
                estadoFiltro, busqueda, numeroPagina, false);
        return "redirect:/mensualidades";
    }

    @PreAuthorize("hasRole('ADMINISTRADOR')")
    @PostMapping("/generar")
    public String generarCuotas(
            @RequestParam(name = "anioGenerar", required = false) String anioGenerar,
            @RequestParam(name = "mesGenerar", required = false) String mesGenerar,
            @RequestParam(name = "anio", required = false) String anio,
            @RequestParam(name = "mes", required = false) String mes,
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "pagina", required = false) String pagina,
            RedirectAttributes redirectAttributes) {

        FiltroPeriodo filtroActual = resolverPeriodo(anio, mes);
        String estadoFiltro = resolverEstado(estado);
        String busqueda = normalizarBusqueda(q);
        int numeroPagina = resolverPagina(pagina);

        YearMonth objetivo = resolverYearMonthEstricto(anioGenerar, mesGenerar);
        if (objetivo == null) {
            AuditoriaMensualidades.rechazar("GENERAR_CUOTAS", null, null, "Período objetivo inválido");
            redirectAttributes.addFlashAttribute(
                    "error", "Selecciona un año y mes válidos para generar cuotas.");
            agregarFiltrosRedirect(redirectAttributes, filtroActual.anio(), filtroActual.mes(),
                    estadoFiltro, busqueda, numeroPagina, false);
            return "redirect:/mensualidades";
        }

        try {
            int creadas = mensualidadService.generarMensualidadesDelMes(objetivo);
            String periodoTexto = formatearPeriodo(objetivo.getYear(), objetivo.getMonthValue());
            if (creadas == 0) {
                redirectAttributes.addFlashAttribute(
                        "exito",
                        "No se crearon cuotas nuevas: todos los alumnos activos ya tenían mensualidad en "
                        + periodoTexto + ".");
            } else {
                redirectAttributes.addFlashAttribute(
                        "exito",
                        "Se generaron " + creadas
                        + (creadas == 1 ? " cuota pendiente" : " cuotas pendientes")
                        + " para " + periodoTexto + ".");
            }

            agregarFiltrosRedirect(redirectAttributes, objetivo.getYear(), objetivo.getMonthValue(),
                    ESTADO_PENDIENTES, busqueda, 1, false);
        } catch (IllegalArgumentException | IllegalStateException e) {
            AuditoriaMensualidades.rechazar("GENERAR_CUOTAS", null, null, e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            agregarFiltrosRedirect(redirectAttributes, filtroActual.anio(), filtroActual.mes(),
                    estadoFiltro, busqueda, numeroPagina, false);
        } catch (RuntimeException e) {
            AuditoriaMensualidades.error("GENERAR_CUOTAS", null, null, e);
            redirectAttributes.addFlashAttribute(
                    "error", "No se pudieron generar las mensualidades. Intenta nuevamente.");
            agregarFiltrosRedirect(redirectAttributes, filtroActual.anio(), filtroActual.mes(),
                    estadoFiltro, busqueda, numeroPagina, false);
        }

        return "redirect:/mensualidades";
    }

    @GetMapping("/pagos/{pagoId}/editar")
    public String mostrarEdicion(
            @PathVariable("pagoId") Long pagoId,
            @RequestParam(name = "anio", required = false) String anio,
            @RequestParam(name = "mes", required = false) String mes,
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "pagina", required = false) String pagina,
            Model model,
            RedirectAttributes redirectAttributes) {

        String estadoFiltro = resolverEstado(estado, ESTADO_PAGADAS);
        String busqueda = normalizarBusqueda(q);
        int numeroPagina = resolverPagina(pagina);

        try {
            Pago pago = mensualidadService.obtenerPagoMensualidad(pagoId);
            FiltroPeriodo periodoVolver = resolverPeriodoParaEdicion(anio, mes, pago);

            PagoMensualidadForm formulario = new PagoMensualidadForm();
            formulario.setMedioPago(pago.getMedioPago());
            formulario.setFechaPago(pago.getFechaPago().toLocalDate());

            model.addAttribute("pagoForm", formulario);
            cargarEdicion(model, pago, periodoVolver.anio(), periodoVolver.mes(),
                    estadoFiltro, busqueda, numeroPagina);

            return "mensualidades/editar-pago";

        } catch (IllegalArgumentException | IllegalStateException e) {
            AuditoriaMensualidades.rechazar("EDITAR_PAGO", null, pagoId, e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            FiltroPeriodo resuelto = resolverPeriodo(anio, mes);
            agregarFiltrosRedirect(redirectAttributes, resuelto.anio(), resuelto.mes(),
                    estadoFiltro, busqueda, numeroPagina, false);
            return "redirect:/mensualidades";
        }
    }

    @PostMapping("/pagos/{pagoId}/editar")
    public String guardarEdicion(
            @PathVariable("pagoId") Long pagoId,
            @ModelAttribute("pagoForm") PagoMensualidadForm formulario,
            BindingResult resultado,
            @RequestParam(name = "anio", required = false) String anio,
            @RequestParam(name = "mes", required = false) String mes,
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "pagina", required = false) String pagina,
            Model model,
            RedirectAttributes redirectAttributes) {

        String estadoFiltro = resolverEstado(estado, ESTADO_PAGADAS);
        String busqueda = normalizarBusqueda(q);
        int numeroPagina = resolverPagina(pagina);
        Pago pago;

        try {
            pago = mensualidadService.obtenerPagoMensualidad(pagoId);
        } catch (IllegalArgumentException | IllegalStateException e) {
            AuditoriaMensualidades.rechazar("EDITAR_PAGO", null, pagoId, e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            FiltroPeriodo resuelto = resolverPeriodo(anio, mes);
            agregarFiltrosRedirect(redirectAttributes, resuelto.anio(), resuelto.mes(),
                    estadoFiltro, busqueda, numeroPagina, false);
            return "redirect:/mensualidades";
        }

        FiltroPeriodo periodoVolver = resolverPeriodoParaEdicion(anio, mes, pago);

        if (resultado.hasErrors()) {
            AuditoriaMensualidades.rechazar("EDITAR_PAGO", pago.getMensualidad().getId(), pagoId, "Formulario inválido");
            model.addAttribute(
                    "error",
                    "Revisa la fecha y el medio de pago.");

            cargarEdicion(model, pago, periodoVolver.anio(), periodoVolver.mes(),
                    estadoFiltro, busqueda, numeroPagina);
            return "mensualidades/editar-pago";
        }

        try {
            mensualidadService.editarPago(
                    pagoId,
                    formulario.getMedioPago(),
                    formulario.getFechaPago());

        } catch (IllegalArgumentException | IllegalStateException e) {
            AuditoriaMensualidades.rechazar("EDITAR_PAGO", pago.getMensualidad().getId(), pagoId, e.getMessage());
            model.addAttribute("error", e.getMessage());
            cargarEdicion(model, pago, periodoVolver.anio(), periodoVolver.mes(),
                    estadoFiltro, busqueda, numeroPagina);

            return "mensualidades/editar-pago";
        } catch (RuntimeException e) {
            AuditoriaMensualidades.error("EDITAR_PAGO", pago.getMensualidad().getId(), pagoId, e);
            model.addAttribute("error", "No se pudo actualizar el pago. Intenta nuevamente.");
            cargarEdicion(model, pago, periodoVolver.anio(), periodoVolver.mes(),
                    estadoFiltro, busqueda, numeroPagina);

            return "mensualidades/editar-pago";
        }

        redirectAttributes.addFlashAttribute(
                "exito", "Pago actualizado correctamente.");

        agregarFiltrosRedirect(redirectAttributes, periodoVolver.anio(), periodoVolver.mes(),
                estadoFiltro, busqueda, numeroPagina, false);
        return "redirect:/mensualidades";
    }

    @PostMapping("/pagos/{pagoId}/anular")
    public String anularPago(
            @PathVariable("pagoId") Long pagoId,
            @ModelAttribute("anularPagoForm") AnularPagoForm formulario,
            BindingResult resultado,
            @RequestParam(name = "anio", required = false) String anio,
            @RequestParam(name = "mes", required = false) String mes,
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "pagina", required = false) String pagina,
            RedirectAttributes redirectAttributes) {

        FiltroPeriodo periodo = resolverPeriodo(anio, mes);
        String estadoFiltro = resolverEstado(estado, ESTADO_PAGADAS);
        String busqueda = normalizarBusqueda(q);
        int numeroPagina = resolverPagina(pagina);
        agregarFiltrosRedirect(redirectAttributes, periodo.anio(), periodo.mes(),
                estadoFiltro, busqueda, numeroPagina, false);

        if (resultado.hasErrors()) {
            AuditoriaMensualidades.rechazar("ANULAR_PAGO", null, pagoId, "Formulario de anulación inválido");
            redirectAttributes.addFlashAttribute(
                    "error", "Ingresa un motivo válido para anular el pago.");
            return "redirect:/mensualidades";
        }

        try {
            MensualidadService.ResultadoAnulacion res = mensualidadService.anularPago(
                    pagoId, formulario.getMotivo());

            if (res.yaAnulado()) {
                redirectAttributes.addFlashAttribute(
                        "exito", "Este pago ya había sido anulado anteriormente.");
            } else {
                String textoEstado = res.estadoMensualidad() == EstadoMensualidad.VENCIDA
                        ? "Vencida" : "Pendiente";
                redirectAttributes.addFlashAttribute(
                        "exito",
                        "Pago anulado correctamente. La cuota volvió a estado " + textoEstado + ".");
            }

        } catch (IllegalArgumentException | IllegalStateException e) {
            AuditoriaMensualidades.rechazar("ANULAR_PAGO", null, pagoId, e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        } catch (RuntimeException e) {
            AuditoriaMensualidades.error("ANULAR_PAGO", null, pagoId, e);
            redirectAttributes.addFlashAttribute(
                    "error",
                    "No se pudo anular el pago. Verifica el estado de la cuota antes de reintentar.");
        }

        return "redirect:/mensualidades";
    }

    @PostMapping("/{mensualidadId}/eliminar")
    public String eliminarMensualidad(
            @PathVariable("mensualidadId") Long mensualidadId,
            @RequestParam(name = "anio", required = false) String anio,
            @RequestParam(name = "mes", required = false) String mes,
            @RequestParam(name = "estado", required = false) String estado,
            @RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "pagina", required = false) String pagina,
            RedirectAttributes redirectAttributes) {

        FiltroPeriodo periodo = resolverPeriodo(anio, mes);
        String estadoFiltro = resolverEstado(estado, ESTADO_PENDIENTES);
        String busqueda = normalizarBusqueda(q);
        int numeroPagina = resolverPagina(pagina);
        agregarFiltrosRedirect(redirectAttributes, periodo.anio(), periodo.mes(),
                estadoFiltro, busqueda, numeroPagina, false);

        try {
            mensualidadService.eliminarMensualidad(mensualidadId);
            redirectAttributes.addFlashAttribute(
                    "exito", "Mensualidad eliminada correctamente.");

        } catch (IllegalArgumentException | IllegalStateException e) {
            AuditoriaMensualidades.rechazar("ELIMINAR_MENSUALIDAD", mensualidadId, null, e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        } catch (RuntimeException e) {
            AuditoriaMensualidades.error("ELIMINAR_MENSUALIDAD", mensualidadId, null, e);
            redirectAttributes.addFlashAttribute(
                    "error",
                    "No se pudo eliminar la mensualidad. Intenta nuevamente.");
        }

        return "redirect:/mensualidades";
    }

    private String mostrarConError(
            Model model,
            int anio,
            int mes,
            String estadoFiltro,
            String busqueda,
            int numeroPagina) {
        model.addAttribute("mostrarFormulario", true);
        model.addAttribute("anularPagoForm", new AnularPagoForm());
        cargarPantalla(model, anio, mes, estadoFiltro, busqueda, numeroPagina, false, true);

        return "mensualidades";
    }

    private void cargarPantalla(
            Model model,
            int anio,
            int mes,
            String estadoFiltro,
            String busqueda,
            int paginaSolicitada,
            boolean verAnulados,
            boolean requierePendientesParaModal) {

        ResumenMensualidadesDTO resumen = mensualidadService.obtenerResumen(anio, mes);

        List<Mensualidad> pendientes = List.of();
        List<Mensualidad> pendientesModal = List.of();
        List<Pago> pagos = List.of();
        Map<Long, Long> diasAtraso = new LinkedHashMap<>();

        int paginaActual = paginaSolicitada;
        int totalPaginas = 1;
        long totalResultados = 0;

        // Carga únicamente los registros del filtro activo (sin duplicar consultas).
        if (ESTADO_PENDIENTES.equals(estadoFiltro)) {
            Page<Mensualidad> pagina = mensualidadService.listarPendientesPaginado(
                    anio, mes, busqueda, paginaSolicitada - 1, tamanoPagina);
            if (pagina.getTotalPages() > 0 && paginaSolicitada > pagina.getTotalPages()) {
                paginaActual = pagina.getTotalPages();
                pagina = mensualidadService.listarPendientesPaginado(
                        anio, mes, busqueda, paginaActual - 1, tamanoPagina);
            }
            pendientes = pagina.getContent();
            totalPaginas = Math.max(1, pagina.getTotalPages());
            totalResultados = pagina.getTotalElements();

            for (Mensualidad cuota : pendientes) {
                long dias = mensualidadService.calcularDiasAtraso(cuota);
                if (dias > 0) {
                    diasAtraso.put(cuota.getId(), dias);
                }
            }
            pendientesModal = mensualidadService.listarPendientesParaSelector(anio, mes);
        } else {
            EstadoPago estadoPagoConsulta = verAnulados
                    ? EstadoPago.ANULADO
                    : EstadoPago.REGISTRADO;
            Page<Pago> pagina = mensualidadService.listarPagosPaginado(
                    anio, mes, busqueda, estadoPagoConsulta, paginaSolicitada - 1, tamanoPagina);
            if (pagina.getTotalPages() > 0 && paginaSolicitada > pagina.getTotalPages()) {
                paginaActual = pagina.getTotalPages();
                pagina = mensualidadService.listarPagosPaginado(
                        anio, mes, busqueda, estadoPagoConsulta, paginaActual - 1, tamanoPagina);
            }
            pagos = pagina.getContent();
            totalPaginas = Math.max(1, pagina.getTotalPages());
            totalResultados = pagina.getTotalElements();

            if (requierePendientesParaModal) {
                pendientesModal = mensualidadService.listarPendientesParaSelector(anio, mes);
            }
        }

        List<Integer> aniosDisponibles = mensualidadService.listarAniosDisponibles();
        if (!aniosDisponibles.contains(anio)) {
            aniosDisponibles = new ArrayList<>(aniosDisponibles);
            aniosDisponibles.add(anio);
            aniosDisponibles.sort(Comparator.reverseOrder());
        }

        YearMonth actual = YearMonth.now(ZONA);
        int anioGenerar = mes == MES_TODOS ? actual.getYear() : anio;
        int mesGenerar = mes == MES_TODOS ? actual.getMonthValue() : mes;

        model.addAttribute("anio", anio);
        model.addAttribute("mes", mes);
        model.addAttribute("todosLosMeses", mes == MES_TODOS);
        model.addAttribute("estadoFiltro", estadoFiltro);
        model.addAttribute("q", busqueda);
        model.addAttribute("verAnulados", verAnulados);
        model.addAttribute("esAdmin", mensualidadService.esAdministrador());

        model.addAttribute("aniosDisponibles", aniosDisponibles);
        model.addAttribute("meses", opcionesMes());
        model.addAttribute("nombresMeses", nombresMesesPorNumero());
        model.addAttribute("nombrePeriodo", formatearPeriodo(anio, mes));

        model.addAttribute("anioGenerar", anioGenerar);
        model.addAttribute("mesGenerar", mesGenerar);
        model.addAttribute("nombrePeriodoGenerar", formatearPeriodo(anioGenerar, mesGenerar));

        model.addAttribute("pendientes", pendientes);
        model.addAttribute("pendientesModal", pendientesModal);
        model.addAttribute("pagos", pagos);
        model.addAttribute("diasAtraso", diasAtraso);

        model.addAttribute("resumen", resumen);
        model.addAttribute("totalPagadas", resumen.pagadas());
        model.addAttribute("totalPendientes", resumen.pendientes());
        model.addAttribute("totalVencidas", resumen.vencidas());
        model.addAttribute("puedeAnularEliminar", mensualidadService.puedeAnularOEliminar());

        model.addAttribute("paginaActual", paginaActual);
        model.addAttribute("totalPaginas", totalPaginas);
        model.addAttribute("totalResultados", totalResultados);

        model.addAttribute("mediosPago", MedioPago.values());
        model.addAttribute("etiquetasMedioPago", etiquetasMedioPago());
        model.addAttribute("fechaActual", LocalDate.now(ZONA));
    }

    private void cargarEdicion(
            Model model,
            Pago pago,
            int anioFiltro,
            int mesFiltro,
            String estadoFiltro,
            String busqueda,
            int numeroPagina) {
        model.addAttribute("pago", pago);
        model.addAttribute("periodoLegible",
                formatearPeriodo(
                        pago.getMensualidad().getAnio(),
                        pago.getMensualidad().getMes()));
        model.addAttribute("anioFiltro", anioFiltro);
        model.addAttribute("mesFiltro", mesFiltro);
        model.addAttribute("estadoFiltro", estadoFiltro);
        model.addAttribute("qFiltro", busqueda);
        model.addAttribute("paginaFiltro", numeroPagina);
        model.addAttribute("mediosPago", MedioPago.values());
        model.addAttribute("etiquetasMedioPago", etiquetasMedioPago());
        model.addAttribute("fechaActual", LocalDate.now(ZONA));
        model.addAttribute("fechaMinima", pago.getAlumno().getFechaIngreso());
    }

    private void agregarFiltrosRedirect(
            RedirectAttributes redirectAttributes,
            int anio,
            int mes,
            String estadoFiltro,
            String busqueda,
            int pagina,
            boolean verAnulados) {
        redirectAttributes.addAttribute("anio", anio);
        redirectAttributes.addAttribute("mes", mes);
        redirectAttributes.addAttribute("estado", estadoFiltro);
        if (busqueda != null && !busqueda.isEmpty()) {
            redirectAttributes.addAttribute("q", busqueda);
        }
        if (pagina > 1) {
            redirectAttributes.addAttribute("pagina", pagina);
        }
        if (verAnulados) {
            redirectAttributes.addAttribute("verAnulados", true);
        }
    }

    private FiltroPeriodo resolverPeriodoParaEdicion(
            String anioTexto, String mesTexto, Pago pago) {
        if ((anioTexto == null || anioTexto.isBlank())
                && (mesTexto == null || mesTexto.isBlank())) {
            return new FiltroPeriodo(
                    pago.getMensualidad().getAnio(),
                    pago.getMensualidad().getMes(),
                    null);
        }
        FiltroPeriodo resuelto = resolverPeriodo(anioTexto, mesTexto);
        if (resuelto.aviso() != null) {
            return new FiltroPeriodo(
                    pago.getMensualidad().getAnio(),
                    pago.getMensualidad().getMes(),
                    null);
        }
        return resuelto;
    }

    /**
     * Valida año y mes (acepta mes=0 para "Todos los meses").
     * Si llegan inválidos, informa al usuario y usa el período actual.
     */
    private FiltroPeriodo resolverPeriodo(String anioTexto, String mesTexto) {
        YearMonth actual = YearMonth.now(ZONA);

        boolean sinAnio = anioTexto == null || anioTexto.isBlank();
        boolean sinMes = mesTexto == null || mesTexto.isBlank();

        if (sinAnio && sinMes) {
            return new FiltroPeriodo(actual.getYear(), actual.getMonthValue(), null);
        }

        try {
            int anio = sinAnio ? actual.getYear() : Integer.parseInt(anioTexto.trim());
            int mes = sinMes ? actual.getMonthValue() : Integer.parseInt(mesTexto.trim());

            if (anio < 1900 || anio > 9999 || mes < MES_TODOS || mes > 12) {
                return new FiltroPeriodo(
                        actual.getYear(),
                        actual.getMonthValue(),
                        "El período indicado no es válido. Se muestra el mes actual ("
                        + formatearPeriodo(actual.getYear(), actual.getMonthValue()) + ").");
            }

            return new FiltroPeriodo(anio, mes, null);

        } catch (NumberFormatException e) {
            return new FiltroPeriodo(
                    actual.getYear(),
                    actual.getMonthValue(),
                    "El año o mes ingresado no es válido. Se muestra el mes actual ("
                    + formatearPeriodo(actual.getYear(), actual.getMonthValue()) + ").");
        }
    }

    private YearMonth resolverYearMonthEstricto(String anioTexto, String mesTexto) {
        if (anioTexto == null || anioTexto.isBlank() || mesTexto == null || mesTexto.isBlank()) {
            return null;
        }
        try {
            int anio = Integer.parseInt(anioTexto.trim());
            int mes = Integer.parseInt(mesTexto.trim());
            if (anio < 1900 || anio > 9999 || mes < 1 || mes > 12) {
                return null;
            }
            return YearMonth.of(anio, mes);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private int resolverPagina(String paginaTexto) {
        if (paginaTexto == null || paginaTexto.isBlank()) {
            return 1;
        }
        try {
            int valor = Integer.parseInt(paginaTexto.trim());
            return Math.max(1, valor);
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    private Long parsearIdOpcional(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        try {
            long id = Long.parseLong(texto.trim());
            return id > 0 ? id : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String normalizarBusqueda(String q) {
        if (q == null) {
            return "";
        }
        String limpio = q.trim();
        return limpio.length() <= BUSQUEDA_MAX ? limpio : limpio.substring(0, BUSQUEDA_MAX);
    }

    private String resolverEstado(String estadoTexto) {
        return resolverEstado(estadoTexto, ESTADO_PENDIENTES);
    }

    private String resolverEstado(String estadoTexto, String porDefecto) {
        if (estadoTexto == null || estadoTexto.isBlank()) {
            return porDefecto;
        }
        String normalizado = estadoTexto.trim().toUpperCase(Locale.ROOT);
        if (ESTADO_PENDIENTES.equals(normalizado) || ESTADO_PAGADAS.equals(normalizado)) {
            return normalizado;
        }
        return porDefecto;
    }

    private static List<OpcionMes> opcionesMes() {
        List<OpcionMes> lista = new ArrayList<>();
        lista.add(new OpcionMes(MES_TODOS, "Todos los meses"));
        Arrays.stream(Month.values())
                .map(m -> new OpcionMes(m.getValue(), nombreMesCapitalizado(m)))
                .forEach(lista::add);
        return List.copyOf(lista);
    }

    private static Map<Integer, String> nombresMesesPorNumero() {
        Map<Integer, String> mapa = new LinkedHashMap<>();
        for (Month m : Month.values()) {
            mapa.put(m.getValue(), nombreMesCapitalizado(m));
        }
        return mapa;
    }

    private static String formatearPeriodo(int anio, int mes) {
        if (mes == MES_TODOS) {
            return "Todos los meses de " + anio;
        }
        return nombreMesCapitalizado(Month.of(mes)) + " " + anio;
    }

    private static String nombreMesCapitalizado(Month mes) {
        String nombre = mes.getDisplayName(TextStyle.FULL, LOCALE_PE);
        if (nombre == null || nombre.isEmpty()) {
            return "";
        }
        return Character.toUpperCase(nombre.charAt(0)) + nombre.substring(1);
    }

    private static Map<String, String> etiquetasMedioPago() {
        Map<String, String> etiquetas = new LinkedHashMap<>();
        etiquetas.put(MedioPago.EFECTIVO.name(), "Efectivo");
        etiquetas.put(MedioPago.YAPE.name(), "Yape");
        etiquetas.put(MedioPago.PLIN.name(), "Plin");
        etiquetas.put(MedioPago.TRANSFERENCIA.name(), "Transferencia");
        etiquetas.put(MedioPago.OTRO.name(), "Otro");
        return etiquetas;
    }

    private record FiltroPeriodo(int anio, int mes, String aviso) {
    }

    public record OpcionMes(int numero, String nombre) {
    }
}