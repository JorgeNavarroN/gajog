package com.utp.gajog.monitoreo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.utp.gajog.monitoreo.RegistroPeticionesFilter.Nivel;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Pruebas del registro de peticiones HTTP (monitoreo con logs por niveles). */
class RegistroPeticionesFilterTest {

    @Test
    void eligeElNivelDeLogSegunLaRespuesta() {
        assertEquals(Nivel.INFO, RegistroPeticionesFilter.nivelPara(200, 50, 1000));
        assertEquals(Nivel.INFO, RegistroPeticionesFilter.nivelPara(302, 50, 1000));
        assertEquals(Nivel.WARN, RegistroPeticionesFilter.nivelPara(404, 50, 1000));
        assertEquals(Nivel.WARN, RegistroPeticionesFilter.nivelPara(200, 1500, 1000));
        assertEquals(Nivel.ERROR, RegistroPeticionesFilter.nivelPara(500, 50, 1000));
    }

    @Test
    void cuentaLosErroresYLasPeticionesLentas() {
        SimpleMeterRegistry registro = new SimpleMeterRegistry();
        RegistroPeticionesFilter filtro = new RegistroPeticionesFilter(registro, 1000);

        filtro.registrar("GET", "/torneos", 500, 20);
        filtro.registrar("GET", "/torneos/1/ranking", 200, 2500);
        filtro.registrar("GET", "/matriculas", 200, 30);

        assertEquals(1.0, registro.counter("gajog.peticiones.errores").count());
        assertEquals(1.0, registro.counter("gajog.peticiones.lentas").count());
    }

    @Test
    void poneYLimpiaElIdDePeticionEnCadaSolicitud() throws Exception {
        RegistroPeticionesFilter filtro = new RegistroPeticionesFilter(new SimpleMeterRegistry(), 1000);
        MockHttpServletRequest peticion = new MockHttpServletRequest("GET", "/torneos");
        String[] idDuranteLaPeticion = new String[1];
        MockFilterChain cadena = new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                idDuranteLaPeticion[0] = MDC.get("idPeticion");
            }
        };

        filtro.doFilter(peticion, new MockHttpServletResponse(), cadena);

        assertEquals(8, idDuranteLaPeticion[0].length());
        assertNull(MDC.get("idPeticion"), "El id no debe quedar en el hilo para la siguiente petición");
    }

    @Test
    void noRegistraArchivosEstaticos() {
        RegistroPeticionesFilter filtro = new RegistroPeticionesFilter(new SimpleMeterRegistry(), 1000);
        assertTrue(filtro.shouldNotFilter(new MockHttpServletRequest("GET", "/css/gajog.css")));
        assertFalse(filtro.shouldNotFilter(new MockHttpServletRequest("GET", "/torneos")));
    }

    @Test
    void evitaQueUnTextoFalsifiqueLineasDelLog() {
        assertEquals("/a_INFO falso", RegistroPeticionesFilter.limpiar("/a\nINFO falso"));
        assertEquals("-", RegistroPeticionesFilter.limpiar(null));
    }
}
