/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.utp.gajog.controller;

import com.utp.gajog.dto.AsistenciaForm;
import com.utp.gajog.dto.CancelarSesionForm;
import com.utp.gajog.dto.OpcionClaseDTO;
import com.utp.gajog.dto.OpcionFechaSesionDTO;
import com.utp.gajog.dto.SesionClaseForm;
import com.utp.gajog.enums.EstadoSesionClase;
import com.utp.gajog.model.SesionClase;
import com.utp.gajog.service.AsistenciaService;
import com.utp.gajog.service.AuditoriaAsistencia;
import com.utp.gajog.service.SesionClaseService;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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
 * Orquestador web del módulo de Asistencia.
 * Toda la lógica de negocio y acceso a datos reside en AsistenciaService y SesionClaseService.
 *
 * @author JORGE
 */
@Controller
@RequestMapping("/asistencias")
public class AsistenciaWebController {

    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("HH:mm");

    private final AsistenciaService asistenciaService;
    private final SesionClaseService sesionClaseService;

    public AsistenciaWebController(
            AsistenciaService asistenciaService,
            SesionClaseService sesionClaseService) {
        this.asistenciaService = asistenciaService;
        this.sesionClaseService = sesionClaseService;
    }

    @InitBinder("asistenciaForm")
    public void configurarFormulario(WebDataBinder binder) {
        binder.setAutoGrowCollectionLimit(500);
        binder.setAllowedFields(
                "detalles[*].alumnoId",
                "detalles[*].estado");
    }

    @InitBinder("sesionForm")
    public void configurarSesion(WebDataBinder binder) {
        binder.setAllowedFields("horarioId", "fecha");
    }

    @InitBinder("cancelarSesionForm")
    public void configurarCancelacion(WebDataBinder binder) {
        binder.setAllowedFields("motivo");
    }

    /** Evita errores 400/500 ante IDs no numéricos o parámetros mal formados en la URL. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public String parametroInvalido(RedirectAttributes redirectAttributes) {
        AuditoriaAsistencia.rechazar("CONSULTA", null, null, "Parámetro de ruta inválido");
        redirectAttributes.addFlashAttribute(
                "error", "El identificador de clase o sesión indicado no es válido.");
        return "redirect:/asistencias";
    }

    /**
     * Pantalla principal con desplegables dependientes Clase -> Fecha.
     * Al elegir ambos, muestra directamente la lista de alumnos SIN crear sesiones en BD.
     */
    @GetMapping
    public String mostrarInicio(
            @RequestParam(name = "grupoId", required = false) String grupoIdTexto,
            @RequestParam(name = "sesion", required = false) String claveSesion,
            Model model) {

        List<OpcionClaseDTO> clases = sesionClaseService.listarClasesDisponibles();
        Long grupoId = parsearId(grupoIdTexto);
        String claveElegida = claveSesion == null ? "" : claveSesion.trim();

        if (grupoIdTexto != null && !grupoIdTexto.isBlank() && grupoId == null) {
            model.addAttribute("error", "La clase seleccionada no es válida.");
        }

        // Preselección automática de la clase en curso cuando el usuario entra sin filtros.
        boolean autoSeleccionada = false;
        if (grupoId == null && (grupoIdTexto == null || grupoIdTexto.isBlank()) && claveElegida.isEmpty()) {
            Optional<SesionClaseService.ClaseEnCurso> enCurso = sesionClaseService.detectarClaseEnCurso();
            if (enCurso.isPresent()) {
                grupoId = enCurso.get().grupoId();
                claveElegida = enCurso.get().claveSesion();
                autoSeleccionada = true;
            }
        }

        final Long grupoBuscado = grupoId;
        OpcionClaseDTO claseSeleccionada = grupoBuscado == null
                ? null
                : clases.stream()
                        .filter(c -> c.grupoId().equals(grupoBuscado))
                        .findFirst()
                        .orElse(null);

        Long grupoFinal = claseSeleccionada != null ? claseSeleccionada.grupoId() : null;
        if (grupoBuscado != null && claseSeleccionada == null) {
            model.addAttribute("error", "La clase seleccionada no existe o no tienes acceso a ella.");
            claveElegida = "";
        }

        List<OpcionFechaSesionDTO> fechas = List.of();
        if (grupoFinal != null) {
            try {
                fechas = sesionClaseService.listarFechasDisponibles(grupoFinal);
            } catch (IllegalArgumentException | IllegalStateException e) {
                AuditoriaAsistencia.rechazar("CONSULTA", null, null, e.getMessage());
                model.addAttribute("error", e.getMessage());
                claseSeleccionada = null;
                grupoFinal = null;
                claveElegida = "";
            }
        }

        SesionClaseService.SeleccionClaseFecha seleccion = null;
        AsistenciaForm asistenciaForm = null;

        if (grupoFinal != null && !claveElegida.isEmpty()) {
            try {
                seleccion = sesionClaseService.validarSeleccion(grupoFinal, claveElegida, true);
                asistenciaForm = asistenciaService.prepararFormularioParaSeleccion(
                        grupoFinal, seleccion.fecha(), seleccion.sesionExistente());
            } catch (IllegalArgumentException | IllegalStateException e) {
                AuditoriaAsistencia.rechazar("CONSULTA", null, null, e.getMessage());
                if (!autoSeleccionada) {
                    model.addAttribute("error", e.getMessage());
                }
                seleccion = null;
                claveElegida = "";
            }
        }

        cargarModeloPantalla(model, clases, claseSeleccionada, fechas, claveElegida, seleccion, asistenciaForm);
        return "asistencias/pantalla";
    }

    /**
     * Ruta por ID de sesión existente: mantiene compatibilidad y evita cualquier error 500 (H14).
     */
    @GetMapping("/sesiones/{sesionId}")
    public String mostrarLista(
            @PathVariable("sesionId") Long sesionId,
            Model model,
            RedirectAttributes redirectAttributes) {

        Optional<SesionClase> sesionOpt;
        try {
            sesionOpt = sesionClaseService.obtenerSesionParaPantalla(sesionId);
        } catch (IllegalArgumentException | IllegalStateException e) {
            AuditoriaAsistencia.rechazar("CONSULTA_SESION", sesionId, null, e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/asistencias";
        }

        if (sesionOpt.isEmpty()) {
            AuditoriaAsistencia.rechazar("CONSULTA_SESION", sesionId, null, "Sesión inexistente");
            redirectAttributes.addFlashAttribute("error", "La sesión de clase solicitada no existe.");
            return "redirect:/asistencias";
        }

        SesionClase sesion = sesionOpt.get();
        Long grupoId = sesion.getHorario().getGrupo().getId();
        String clave = SesionClaseService.construirClave(sesion.getHorario().getId(), sesion.getFecha());

        try {
            AsistenciaForm asistenciaForm = asistenciaService.prepararFormularioParaSeleccion(
                    grupoId, sesion.getFecha(), sesion);

            List<OpcionClaseDTO> clases = sesionClaseService.listarClasesDisponibles();
            OpcionClaseDTO claseSeleccionada = clases.stream()
                    .filter(c -> c.grupoId().equals(grupoId))
                    .findFirst()
                    .orElse(null);

            List<OpcionFechaSesionDTO> fechas = new ArrayList<>(
                    sesionClaseService.listarFechasDisponibles(grupoId));

            boolean presenteEnLista = fechas.stream().anyMatch(f -> f.clave().equals(clave));
            if (!presenteEnLista) {
                fechas.add(new OpcionFechaSesionDTO(
                        clave,
                        sesion.getHorario().getId(),
                        sesion.getFecha(),
                        sesion.getHoraInicio(),
                        sesion.getHoraFin(),
                        sesion.getId(),
                        sesion.getEstado(),
                        !asistenciaForm.getDetalles().isEmpty(),
                        sesion.getEstado() == EstadoSesionClase.CANCELADA,
                        SesionClaseService.construirEtiquetaFecha(
                                sesion.getFecha(), sesion.getHoraInicio(), sesion.getHoraFin(),
                                sesion.getEstado() == EstadoSesionClase.CANCELADA,
                                true)));
            }

            SesionClaseService.SeleccionClaseFecha seleccion = new SesionClaseService.SeleccionClaseFecha(
                    sesion.getHorario().getGrupo(),
                    sesion.getHorario(),
                    sesion.getFecha(),
                    clave,
                    sesion);

            cargarModeloPantalla(model, clases, claseSeleccionada, fechas, clave, seleccion, asistenciaForm);
            return "asistencias/pantalla";

        } catch (IllegalArgumentException | IllegalStateException e) {
            AuditoriaAsistencia.rechazar("CONSULTA_SESION", sesionId, null, e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            redirectAttributes.addAttribute("grupoId", grupoId);
            return "redirect:/asistencias";
        }
    }

    /**
     * Guarda la asistencia de la clase y fecha elegidas.
     * Si la sesión no existía en BD, se crea de forma idempotente dentro de esta misma transacción.
     */
    @PostMapping("/guardar")
    public String guardarPorClaseYFecha(
            @RequestParam(name = "grupoId", required = false) Long grupoId,
            @RequestParam(name = "sesion", required = false) String claveSesion,
            @ModelAttribute("asistenciaForm") AsistenciaForm formulario,
            BindingResult resultado,
            RedirectAttributes redirectAttributes) {

        if (grupoId != null) {
            redirectAttributes.addAttribute("grupoId", grupoId);
        }
        if (claveSesion != null && !claveSesion.isBlank()) {
            redirectAttributes.addAttribute("sesion", claveSesion.trim());
        }

        if (resultado.hasErrors()) {
            AuditoriaAsistencia.rechazar("GUARDAR_ASISTENCIA", null, null, "Valores de asistencia inválidos");
            redirectAttributes.addFlashAttribute(
                    "error", "Revisa los valores de asistencia enviados.");
            return "redirect:/asistencias";
        }

        try {
            AsistenciaService.ResultadoGuardado res = asistenciaService
                    .guardarPorClaseYFecha(grupoId, claveSesion, formulario);

            redirectAttributes.addFlashAttribute(
                    "exito",
                    "Asistencia guardada correctamente ("
                    + res.presentes() + (res.presentes() == 1 ? " presente, " : " presentes, ")
                    + res.ausentes() + (res.ausentes() == 1 ? " ausente)." : " ausentes)."));

        } catch (IllegalArgumentException | IllegalStateException e) {
            AuditoriaAsistencia.rechazar("GUARDAR_ASISTENCIA", null, null, e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        } catch (RuntimeException e) {
            AuditoriaAsistencia.error("GUARDAR_ASISTENCIA", null, null, e);
            redirectAttributes.addFlashAttribute(
                    "error", "No se pudo guardar la asistencia. Intenta nuevamente.");
        }

        return "redirect:/asistencias";
    }

    /** Cancela una clase por feriado o imprevisto bloqueando su registro de asistencia (P5). */
    @PostMapping("/cancelar")
    public String cancelarClase(
            @RequestParam(name = "grupoId", required = false) Long grupoId,
            @RequestParam(name = "sesion", required = false) String claveSesion,
            @ModelAttribute("cancelarSesionForm") CancelarSesionForm formulario,
            BindingResult resultado,
            RedirectAttributes redirectAttributes) {

        if (grupoId != null) {
            redirectAttributes.addAttribute("grupoId", grupoId);
        }

        if (resultado.hasErrors()) {
            AuditoriaAsistencia.rechazar("CANCELAR_SESION", null, null, "Formulario de cancelación inválido");
            redirectAttributes.addFlashAttribute("error", "Ingresa un motivo válido para cancelar la clase.");
            if (claveSesion != null && !claveSesion.isBlank()) {
                redirectAttributes.addAttribute("sesion", claveSesion.trim());
            }
            return "redirect:/asistencias";
        }

        try {
            SesionClaseService.ResultadoCancelacion res = sesionClaseService.cancelarSesion(
                    grupoId, claveSesion, formulario.getMotivo());

            if (res.yaCancelada()) {
                redirectAttributes.addFlashAttribute("exito", "Esta clase ya se encontraba cancelada.");
            } else {
                redirectAttributes.addFlashAttribute(
                        "exito", "Clase marcada como cancelada. No se registrará asistencia en esta fecha.");
            }

        } catch (IllegalArgumentException | IllegalStateException e) {
            AuditoriaAsistencia.rechazar("CANCELAR_SESION", null, null, e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            if (claveSesion != null && !claveSesion.isBlank()) {
                redirectAttributes.addAttribute("sesion", claveSesion.trim());
            }
        } catch (RuntimeException e) {
            AuditoriaAsistencia.error("CANCELAR_SESION", null, null, e);
            redirectAttributes.addFlashAttribute(
                    "error", "No se pudo cancelar la clase. Intenta nuevamente.");
            if (claveSesion != null && !claveSesion.isBlank()) {
                redirectAttributes.addAttribute("sesion", claveSesion.trim());
            }
        }

        return "redirect:/asistencias";
    }

    /** Mantiene compatibilidad con POST /asistencias/sesiones/{sesionId}. */
    @PostMapping("/sesiones/{sesionId}")
    public String guardarLista(
            @PathVariable("sesionId") Long sesionId,
            @ModelAttribute("asistenciaForm") AsistenciaForm formulario,
            BindingResult resultado,
            RedirectAttributes redirectAttributes) {

        if (resultado.hasErrors()) {
            AuditoriaAsistencia.rechazar("GUARDAR_ASISTENCIA", sesionId, null, "Valores de asistencia inválidos");
            redirectAttributes.addFlashAttribute(
                    "error", "Revisa los valores de asistencia enviados.");
            return "redirect:/asistencias/sesiones/" + sesionId;
        }

        try {
            AsistenciaService.ResultadoGuardado res = asistenciaService.guardar(sesionId, formulario);
            redirectAttributes.addFlashAttribute(
                    "exito",
                    "Asistencia guardada correctamente ("
                    + res.presentes() + (res.presentes() == 1 ? " presente, " : " presentes, ")
                    + res.ausentes() + (res.ausentes() == 1 ? " ausente)." : " ausentes)."));

        } catch (IllegalArgumentException | IllegalStateException e) {
            AuditoriaAsistencia.rechazar("GUARDAR_ASISTENCIA", sesionId, null, e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        } catch (RuntimeException e) {
            AuditoriaAsistencia.error("GUARDAR_ASISTENCIA", sesionId, null, e);
            redirectAttributes.addFlashAttribute(
                    "error", "No se pudo guardar la asistencia. Intenta nuevamente.");
        }

        return "redirect:/asistencias/sesiones/" + sesionId;
    }

    /** Compatibilidad si algún cliente envía POST /asistencias/sesiones. */
    @PostMapping("/sesiones")
    public String abrirSesion(
            @ModelAttribute("sesionForm") SesionClaseForm formulario,
            BindingResult resultado,
            RedirectAttributes redirectAttributes) {

        if (resultado.hasErrors()) {
            redirectAttributes.addFlashAttribute("error", "Revisa la clase y la fecha seleccionadas.");
            return "redirect:/asistencias";
        }

        try {
            Long sesionId = sesionClaseService.abrirSesion(formulario);
            return "redirect:/asistencias/sesiones/" + sesionId;
        } catch (IllegalArgumentException | IllegalStateException e) {
            AuditoriaAsistencia.rechazar("ABRIR_SESION", null, formulario.getHorarioId(), e.getMessage());
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/asistencias";
        }
    }

    private void cargarModeloPantalla(
            Model model,
            List<OpcionClaseDTO> clases,
            OpcionClaseDTO claseSeleccionada,
            List<OpcionFechaSesionDTO> fechas,
            String claveSeleccionada,
            SesionClaseService.SeleccionClaseFecha seleccion,
            AsistenciaForm asistenciaForm) {

        model.addAttribute("clases", clases);
        model.addAttribute("grupoIdSeleccionado", claseSeleccionada != null ? claseSeleccionada.grupoId() : null);
        model.addAttribute("claseSeleccionada", claseSeleccionada);
        model.addAttribute("fechas", fechas);
        model.addAttribute("sesionClave", claveSeleccionada);
        model.addAttribute("diasAtras", sesionClaseService.getDiasAtras());
        model.addAttribute("diasEdicion", sesionClaseService.getDiasEdicion());
        model.addAttribute("cancelarSesionForm", new CancelarSesionForm());

        boolean mostrarLista = seleccion != null && asistenciaForm != null;
        model.addAttribute("mostrarLista", mostrarLista);
        model.addAttribute("asistenciaForm", asistenciaForm != null ? asistenciaForm : new AsistenciaForm());

        if (seleccion != null) {
            SesionClase sesion = seleccion.sesionExistente();
            boolean puedeEditar = sesionClaseService.puedeEditarFecha(seleccion.fecha());
            boolean puedeCancelar = puedeEditar
                    && (sesion == null || sesion.getEstado() == EstadoSesionClase.PROGRAMADA
                            || sesion.getEstado() == EstadoSesionClase.EN_CURSO);

            long cantidadMarcables = asistenciaForm.getDetalles().stream()
                    .filter(d -> d.getIndiceFormulario() != null)
                    .count();

            model.addAttribute("sesion", sesion);
            model.addAttribute("anioClase", seleccion.fecha().getYear());
            model.addAttribute("mesClase", seleccion.fecha().getMonthValue());
            model.addAttribute("fechaClaseLegible", seleccion.fecha().format(FORMATO_FECHA));
            model.addAttribute("horarioClaseLegible",
                    seleccion.horario().getHoraInicio().format(FORMATO_HORA)
                    + " – "
                    + seleccion.horario().getHoraFin().format(FORMATO_HORA));
            model.addAttribute("estadoSesionTexto", formatearEstadoSesion(sesion));
            model.addAttribute("estadoSesionClaseCss", claseCssEstadoSesion(sesion));
            model.addAttribute("soloLectura", !puedeEditar);
            model.addAttribute("puedeCancelarClase", puedeCancelar);
            model.addAttribute("hayMarcables", cantidadMarcables > 0);
        } else {
            model.addAttribute("sesion", null);
            model.addAttribute("anioClase", null);
            model.addAttribute("mesClase", null);
            model.addAttribute("fechaClaseLegible", null);
            model.addAttribute("horarioClaseLegible", null);
            model.addAttribute("estadoSesionTexto", null);
            model.addAttribute("estadoSesionClaseCss", null);
            model.addAttribute("soloLectura", false);
            model.addAttribute("puedeCancelarClase", false);
            model.addAttribute("hayMarcables", false);
        }
    }

    private static String formatearEstadoSesion(SesionClase sesion) {
        if (sesion == null) {
            return "Sin registrar";
        }
        return switch (sesion.getEstado()) {
            case PROGRAMADA -> "Programada";
            case EN_CURSO -> "En curso";
            case FINALIZADA -> "Asistencia registrada";
            case CANCELADA -> "Cancelada";
        };
    }

    private static String claseCssEstadoSesion(SesionClase sesion) {
        if (sesion == null) {
            return "asistencia-badge-pendiente";
        }
        return switch (sesion.getEstado()) {
            case FINALIZADA -> "asistencia-badge-ok";
            case CANCELADA -> "asistencia-badge-cancelada";
            default -> "asistencia-badge-pendiente";
        };
    }

    private static Long parsearId(String texto) {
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
}