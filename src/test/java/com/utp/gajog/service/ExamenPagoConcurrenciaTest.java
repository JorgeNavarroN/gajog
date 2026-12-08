package com.utp.gajog.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.utp.gajog.enums.MedioPago;
import com.utp.gajog.model.Alumno;
import com.utp.gajog.model.Cinturon;
import com.utp.gajog.model.CriterioExamen;
import com.utp.gajog.model.Matricula;
import com.utp.gajog.model.Persona;
import com.utp.gajog.repository.AlumnoRepository;
import com.utp.gajog.repository.AsistenciaRepository;
import com.utp.gajog.repository.CinturonRepository;
import com.utp.gajog.repository.CriterioExamenRepository;
import com.utp.gajog.repository.HistorialCinturonesRepository;
import com.utp.gajog.repository.ExamenRepository;
import com.utp.gajog.repository.MatriculaRepository;
import com.utp.gajog.repository.PagoRepository;
import com.utp.gajog.repository.PersonaRepository;
import com.utp.gajog.repository.TarifaRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@DataJpaTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:examen-pagos;MODE=MySQL;DB_CLOSE_DELAY=-1;NON_KEYWORDS=VALUE,YEAR,MONTH",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.config.import=",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.jpa.show-sql=false",
    "gajog.datos-prueba.enabled=false"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ExamenPagoService.class, ExamenEvaluacionService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ExamenPagoConcurrenciaTest {

    @Autowired ExamenPagoService servicio;
    @Autowired ExamenEvaluacionService evaluacion;
    @Autowired AlumnoRepository alumnos;
    @Autowired PersonaRepository personas;
    @Autowired CinturonRepository cinturones;
    @Autowired ExamenRepository examenes;
    @Autowired PagoRepository pagos;
    @Autowired CriterioExamenRepository criterios;
    @Autowired HistorialCinturonesRepository historial;
    @MockitoBean MatriculaRepository matriculas;
    @MockitoBean TarifaRepository tarifas;
    @MockitoBean AsistenciaRepository asistencias;

    @Test
    void dosPrimerosCobrosSimultaneosGeneranUnSoloExamenYUnSoloPago() throws Exception {
        Cinturon blanco = new Cinturon();
        blanco.setNombre("Blanco");
        blanco.setColor("BLANCO");
        blanco.setOrden(1);
        blanco = cinturones.saveAndFlush(blanco);
        Cinturon amarillo = new Cinturon();
        amarillo.setNombre("Amarillo");
        amarillo.setColor("AMARILLO");
        amarillo.setOrden(2);
        cinturones.saveAndFlush(amarillo);

        Persona persona = new Persona();
        persona.setDni("11112222");
        persona.setNombres("Alumno");
        persona.setApellidos("Prueba");
        persona = personas.saveAndFlush(persona);
        Alumno alumno = new Alumno();
        alumno.setPersona(persona);
        alumno.setCinturonActual(blanco);
        alumno.setFechaIngreso(LocalDate.of(2025, 1, 1));
        Long alumnoId = alumnos.saveAndFlush(alumno).getId();
        when(matriculas.findByAlumno_IdAndEstado(anyLong(), any()))
                .thenReturn(List.of(new Matricula()));

        CountDownLatch preparados = new CountDownLatch(2);
        CountDownLatch inicio = new CountDownLatch(1);
        Callable<Integer> cobrar = () -> {
            preparados.countDown();
            if (!inicio.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("No se inició la prueba concurrente.");
            }
            try {
                servicio.registrarPagoExamen(alumnoId, new BigDecimal("80.00"),
                        MedioPago.EFECTIVO, LocalDate.now(ZoneId.of("America/Lima")));
                return 1;
            } catch (IllegalStateException error) {
                assertEquals("El examen ya tiene un pago registrado.", error.getMessage());
                return 0;
            }
        };

        try (var ejecutor = Executors.newFixedThreadPool(2)) {
            var primero = ejecutor.submit(cobrar);
            var segundo = ejecutor.submit(cobrar);
            if (!preparados.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("No se prepararon las dos solicitudes.");
            }
            inicio.countDown();
            assertEquals(1, primero.get(20, TimeUnit.SECONDS) + segundo.get(20, TimeUnit.SECONDS));
        }
        assertEquals(1, examenes.count());
        assertEquals(1, pagos.count());

        CriterioExamen criterio = new CriterioExamen();
        criterio.setNombre("Técnica");
        criterio.setPuntajeMaximo(new BigDecimal("100"));
        Long criterioId = criterios.saveAndFlush(criterio).getId();
        Long examenId = examenes.findFirstByAlumno_IdOrderByIdDesc(alumnoId).orElseThrow().getId();
        evaluacion.registrarResultado(examenId, alumnoId,
                Map.of(criterioId, new BigDecimal("70")), null);
        assertEquals(1, historial.count());
    }
}
