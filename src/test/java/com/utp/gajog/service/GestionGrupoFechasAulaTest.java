/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.utp.gajog.service;

import com.utp.gajog.dto.GrupoForm;
import com.utp.gajog.enums.DiaSemana;
import com.utp.gajog.model.*;
import com.utp.gajog.repository.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 *
 * @author JORGE
 */
@ExtendWith(MockitoExtension.class)
class GestionGrupoFechasAulaTest {

    @Mock
    private GrupoRepository grupoRepository;

    @Mock
    private CategoriaRepository categoriaRepository;

    @Mock
    private InstructorRepository instructorRepository;

    @Mock
    private HorarioRepository horarioRepository;

    @Mock
    private AulaRepository aulaRepository;

    @InjectMocks
    private GestionGrupoService servicio;

    private GrupoForm formulario;
    private Aula aula;

    private final LocalDate inicio = LocalDate.of(2027, 3, 6);
    private final LocalDate fin = LocalDate.of(2027, 4, 6);
    private final LocalTime horaInicio = LocalTime.of(16, 0);
    private final LocalTime horaFin = LocalTime.of(17, 45);

    @BeforeEach
    void prepararFormulario() {
        formulario = new GrupoForm();
        formulario.setNombre("Grupo prueba");
        formulario.setCategoriaId(1L);
        formulario.setInstructorId(2L);
        formulario.setCupoMaximo(10);
        formulario.setFechaInicio(inicio);
        formulario.setFechaFin(fin);

        var horario = formulario.getHorarios().get(0);
        horario.setDiaSemana(DiaSemana.MIERCOLES);
        horario.setHoraInicio(horaInicio);
        horario.setHoraFin(horaFin);
        horario.setAulaId(3L);

        aula = new Aula();
        aula.setId(3L);
        aula.setNombre("Aula A");
        aula.setActivo(true);
    }

    private void prepararConsultas() {
        Instructor instructor = new Instructor();
        instructor.setId(2L);

        Categoria categoria = new Categoria();
        categoria.setId(1L);
        categoria.setActivo(true);

        when(instructorRepository.findByIdConBloqueo(2L))
                .thenReturn(Optional.of(instructor));

        when(categoriaRepository.findById(1L))
                .thenReturn(Optional.of(categoria));

        when(aulaRepository.findByIdConBloqueo(3L))
                .thenReturn(Optional.of(aula));

        // Los contadores de cruces devuelven 0 por defecto en Mockito.
    }

    @Test
    void guardaFechasYAulaCuandoNoHayCruces() {
        prepararConsultas();

        when(aulaRepository.findById(3L))
                .thenReturn(Optional.of(aula));

        when(grupoRepository.save(any(Grupo.class)))
                .thenAnswer(invocacion -> {
                    Grupo grupo = invocacion.getArgument(0);
                    grupo.setId(10L);
                    return grupo;
                });

        Long id = servicio.crear(formulario);

        assertEquals(10L, id);

        var grupoCaptor = ArgumentCaptor.forClass(Grupo.class);
        verify(grupoRepository).save(grupoCaptor.capture());

        Grupo guardado = grupoCaptor.getValue();
        assertEquals(inicio, guardado.getFechaInicio());
        assertEquals(fin, guardado.getFechaFin());

        var horarioCaptor = ArgumentCaptor.forClass(Horario.class);
        verify(horarioRepository).save(horarioCaptor.capture());

        Horario horario = horarioCaptor.getValue();
        assertSame(aula, horario.getAula());
        assertSame(guardado, horario.getGrupo());

        verify(horarioRepository).contarCrucesInstructorEnPeriodo(
                2L, DiaSemana.MIERCOLES,
                horaInicio, horaFin, inicio, fin);

        verify(horarioRepository).contarCrucesAulaEnPeriodo(
                3L, DiaSemana.MIERCOLES,
                horaInicio, horaFin, inicio, fin);
    }

    @Test
    void rechazaFechaFinalAnteriorAlInicio() {
        formulario.setFechaFin(inicio.minusDays(1));

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> servicio.crear(formulario));

        assertTrue(error.getMessage().contains("fecha de fin"));

        verifyNoInteractions(
                grupoRepository, categoriaRepository,
                instructorRepository, horarioRepository, aulaRepository);
    }

    @Test
    void rechazaHorarioSinAula() {
        formulario.getHorarios().get(0).setAulaId(null);

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> servicio.crear(formulario));

        assertTrue(error.getMessage().contains("aula"));

        verifyNoInteractions(
                grupoRepository, categoriaRepository,
                instructorRepository, horarioRepository, aulaRepository);
    }

    @Test
    void rechazaCruceDeInstructorSinGuardar() {
        prepararConsultas();

        when(horarioRepository.contarCrucesInstructorEnPeriodo(
                2L, DiaSemana.MIERCOLES,
                horaInicio, horaFin, inicio, fin))
                .thenReturn(1L);

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> servicio.crear(formulario));

        assertTrue(error.getMessage().contains("instructor"));
        verify(grupoRepository, never()).save(any(Grupo.class));
        verify(horarioRepository, never()).save(any(Horario.class));
    }

    @Test
    void rechazaCruceDeAulaSinGuardar() {
        prepararConsultas();

        when(horarioRepository.contarCrucesAulaEnPeriodo(
                3L, DiaSemana.MIERCOLES,
                horaInicio, horaFin, inicio, fin))
                .thenReturn(1L);

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> servicio.crear(formulario));

        assertTrue(error.getMessage().contains("aula"));
        verify(grupoRepository, never()).save(any(Grupo.class));
        verify(horarioRepository, never()).save(any(Horario.class));
    }
}
