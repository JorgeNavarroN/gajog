package com.utp.gajog.monitoreo;

import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * MONITOREO: registra cada petición HTTP en el log con su tiempo de respuesta.
 *
 * <p>Ejemplo de línea en logs/gajog.log:
 * <pre>
 * 2026-11-30 19:02:11.425 | INFO  | a1b2c3d4 | admin | PETICIONES | GET /torneos -> 200 (38 ms)
 * 2026-11-30 19:02:15.010 | WARN  | 9f8e7d6c | admin | PETICIONES | LENTA GET /torneos/1/ranking -> 200 (1520 ms)
 * </pre>
 *
 * <p>Nivel según el resultado: INFO normal, WARN si es 4xx o lenta, ERROR si es 5xx.
 * Además pone en el MDC un {@code idPeticion} para seguir todas las líneas
 * de una misma petición y el {@code usuario} que la hizo.
 */
@Component
public class RegistroPeticionesFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger("PETICIONES");

    private final MeterRegistry registro;
    private final long umbralLentoMs;

    public RegistroPeticionesFilter(MeterRegistry registro,
            @Value("${gajog.monitoreo.umbral-lento-ms:1000}") long umbralLentoMs) {
        this.registro = registro;
        this.umbralLentoMs = umbralLentoMs;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest peticion, HttpServletResponse respuesta,
            FilterChain cadena) throws ServletException, IOException {
        long inicio = System.nanoTime();
        MDC.put("idPeticion", UUID.randomUUID().toString().substring(0, 8));
        MDC.put("usuario", usuarioActual());
        try {
            cadena.doFilter(peticion, respuesta);
        } finally {
            long ms = (System.nanoTime() - inicio) / 1_000_000;
            registrar(peticion.getMethod(), ruta(peticion), respuesta.getStatus(), ms);
            MDC.remove("idPeticion");
            MDC.remove("usuario");
        }
    }

    /** No se registran archivos estáticos ni el sondeo de Prometheus. */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest peticion) {
        String ruta = ruta(peticion);
        return ruta.startsWith("/css/") || ruta.startsWith("/js/") || ruta.startsWith("/img/")
                || ruta.equals("/favicon.ico") || ruta.equals("/actuator/prometheus");
    }

    void registrar(String metodo, String ruta, int estado, long ms) {
        Nivel nivel = nivelPara(estado, ms, umbralLentoMs);
        String prefijo = ms >= umbralLentoMs ? "LENTA " : "";
        String mensaje = "{}{} {} -> {} ({} ms)";
        switch (nivel) {
            case ERROR -> log.error(mensaje, prefijo, metodo, limpiar(ruta), estado, ms);
            case WARN -> log.warn(mensaje, prefijo, metodo, limpiar(ruta), estado, ms);
            default -> log.info(mensaje, prefijo, metodo, limpiar(ruta), estado, ms);
        }
        if (ms >= umbralLentoMs) {
            registro.counter("gajog.peticiones.lentas").increment();
        }
        if (estado >= 500) {
            registro.counter("gajog.peticiones.errores").increment();
        }
    }

    /** Nivel de log que corresponde a una respuesta. */
    static Nivel nivelPara(int estado, long ms, long umbralLentoMs) {
        if (estado >= 500) {
            return Nivel.ERROR;
        }
        if (estado >= 400 || ms >= umbralLentoMs) {
            return Nivel.WARN;
        }
        return Nivel.INFO;
    }

    enum Nivel { INFO, WARN, ERROR }

    private static String ruta(HttpServletRequest peticion) {
        String uri = peticion.getRequestURI();
        String contexto = peticion.getContextPath();
        if (contexto != null && !contexto.isEmpty() && uri.startsWith(contexto)) {
            uri = uri.substring(contexto.length());
        }
        return uri.isEmpty() ? "/" : uri;
    }

    private static String usuarioActual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return "anonimo";
        }
        return limpiar(auth.getName());
    }

    /** A09: evita que un texto con saltos de línea falsifique líneas del log. */
    static String limpiar(String texto) {
        if (texto == null) {
            return "-";
        }
        String limpio = texto.replaceAll("[\\r\\n\\t]", "_");
        return limpio.length() > 150 ? limpio.substring(0, 150) : limpio;
    }
}
