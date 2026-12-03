package com.utp.gajog.monitoreo;

import com.utp.gajog.mantenimiento.RespaldoBaseDatosService;
import com.utp.gajog.mantenimiento.ResultadoRespaldo;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * MONITOREO y MANTENIMIENTO: panel del administrador.
 * Muestra salud, rendimiento, seguridad, respaldos y los últimos logs.
 */
@Controller
@RequestMapping("/monitoreo")
@PreAuthorize("hasRole('ADMINISTRADOR')")
public class MonitoreoController {

    private final MonitoreoService monitoreo;
    private final RespaldoBaseDatosService respaldos;

    public MonitoreoController(MonitoreoService monitoreo, RespaldoBaseDatosService respaldos) {
        this.monitoreo = monitoreo;
        this.respaldos = respaldos;
    }

    @GetMapping
    public String panel(@RequestParam(defaultValue = "general") String log, Model modelo) {
        modelo.addAttribute("estado", monitoreo.estadoActual());
        modelo.addAttribute("logSeleccionado", log);
        modelo.addAttribute("lineas", monitoreo.ultimasLineas(log, 40));
        modelo.addAttribute("ultimoRespaldo", respaldos.ultimoResultado());
        modelo.addAttribute("respaldos", archivos());
        modelo.addAttribute("carpetaRespaldos", respaldos.carpeta().toString());
        modelo.addAttribute("diasRetencion", respaldos.diasRetencion());
        return "monitoreo";
    }

    @PostMapping("/respaldo")
    public String respaldarAhora(RedirectAttributes atributos) {
        ResultadoRespaldo r = respaldos.respaldar("MANUAL");
        if (r.exitoso()) {
            atributos.addFlashAttribute("mensaje", "Respaldo generado: " + r.archivo()
                    + " (" + r.tablas() + " tablas, " + r.filas() + " filas, " + r.tamanoLegible() + ")");
        } else {
            atributos.addFlashAttribute("error", "No se pudo generar el respaldo. Revisa logs/errores.log.");
        }
        return "redirect:/monitoreo";
    }

    /** Lista de respaldos para la tabla del panel. */
    private List<FilaRespaldo> archivos() {
        return respaldos.listarArchivos().stream().limit(10).map(p -> {
            try {
                Instant fecha = Files.getLastModifiedTime(p).toInstant();
                return new FilaRespaldo(p.getFileName().toString(),
                        LocalDateTime.ofInstant(fecha, ZoneId.systemDefault()), Files.size(p) / 1024);
            } catch (java.io.IOException e) {
                return new FilaRespaldo(p.getFileName().toString(), null, 0);
            }
        }).toList();
    }

    public record FilaRespaldo(String nombre, LocalDateTime fecha, long kb) {
    }

}
