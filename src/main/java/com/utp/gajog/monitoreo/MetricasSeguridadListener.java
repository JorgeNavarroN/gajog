package com.utp.gajog.monitoreo;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.authentication.event.AbstractAuthenticationFailureEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.security.authorization.event.AuthorizationDeniedEvent;
import org.springframework.stereotype.Component;

/**
 * MONITOREO: métricas de seguridad del sistema (Micrometer).
 * Se ven en /monitoreo y en /actuator/metrics/gajog.login.
 */
@Component
public class MetricasSeguridadListener {

    private final Counter loginsCorrectos;
    private final Counter loginsFallidos;
    private final Counter accesosDenegados;

    public MetricasSeguridadListener(MeterRegistry registro) {
        this.loginsCorrectos = Counter.builder("gajog.login")
                .tag("resultado", "correcto")
                .description("Inicios de sesión correctos")
                .register(registro);
        this.loginsFallidos = Counter.builder("gajog.login")
                .tag("resultado", "fallido")
                .description("Inicios de sesión fallidos")
                .register(registro);
        this.accesosDenegados = Counter.builder("gajog.acceso.denegado")
                .description("Intentos de entrar a una pantalla sin permiso")
                .register(registro);
    }

    @EventListener
    public void alIniciarSesion(AuthenticationSuccessEvent evento) {
        loginsCorrectos.increment();
    }

    @EventListener
    public void alFallarLogin(AbstractAuthenticationFailureEvent evento) {
        loginsFallidos.increment();
    }

    @EventListener
    public void alDenegarAcceso(AuthorizationDeniedEvent<?> evento) {
        Authentication auth = evento.getAuthentication().get();
        if (auth == null || auth instanceof AnonymousAuthenticationToken) {
            return; // visitante sin sesión: no es un acceso denegado real
        }
        accesosDenegados.increment();
    }
}
