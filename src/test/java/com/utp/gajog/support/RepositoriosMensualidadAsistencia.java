package com.utp.gajog.support;

import com.utp.gajog.enums.DiaSemana;
import com.utp.gajog.enums.EstadoAlumno;
import com.utp.gajog.enums.EstadoMatricula;
import com.utp.gajog.enums.EstadoMensualidad;
import com.utp.gajog.enums.EstadoPago;
import com.utp.gajog.enums.TipoPago;
import com.utp.gajog.model.Alumno;
import com.utp.gajog.model.Asistencia;
import com.utp.gajog.model.Horario;
import com.utp.gajog.model.Instructor;
import com.utp.gajog.model.Matricula;
import com.utp.gajog.model.Mensualidad;
import com.utp.gajog.model.Pago;
import com.utp.gajog.model.Persona;
import com.utp.gajog.model.SesionClase;
import com.utp.gajog.model.Tarifa;
import com.utp.gajog.model.Usuario;
import com.utp.gajog.repository.AsistenciaConsultaRepository;
import com.utp.gajog.repository.AsistenciaRepository;
import com.utp.gajog.repository.HorarioRepository;
import com.utp.gajog.repository.InstructorRepository;
import com.utp.gajog.repository.MatriculaAsistenciaRepository;
import com.utp.gajog.repository.MatriculaRepository;
import com.utp.gajog.repository.MensualidadRepository;
import com.utp.gajog.repository.PagoMensualidadRepository;
import com.utp.gajog.repository.SesionClaseRepository;
import com.utp.gajog.repository.TarifaRepository;
import com.utp.gajog.repository.UsuarioRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

/**
 * Repositorios en memoria para las pruebas unitarias de Mensualidades y
 * Asistencia. Reutiliza RepositorioEnMemoria sin modificar los tests
 * existentes.
 */
public final class RepositoriosMensualidadAsistencia {

    private RepositoriosMensualidadAsistencia() {
    }

    private static boolean coincideBusqueda(Persona persona, String q) {
        if (q == null || q.isBlank()) {
            return true;
        }
        String filtro = q.trim().toLowerCase(Locale.ROOT);
        String apellidosNombres = (persona.getApellidos() + " " + persona.getNombres()).toLowerCase(Locale.ROOT);
        String nombresApellidos = (persona.getNombres() + " " + persona.getApellidos()).toLowerCase(Locale.ROOT);
        String dni = persona.getDni() == null ? "" : persona.getDni().toLowerCase(Locale.ROOT);
        return apellidosNombres.contains(filtro)
                || nombresApellidos.contains(filtro)
                || dni.contains(filtro);
    }

    private static <T> Page<T> paginar(List<T> total, Pageable pageable) {
        int inicio = (int) pageable.getOffset();
        if (inicio >= total.size()) {
            return new PageImpl<>(List.of(), pageable, total.size());
        }
        int fin = Math.min(inicio + pageable.getPageSize(), total.size());
        return new PageImpl<>(total.subList(inicio, fin), pageable, total.size());
    }

    public static class Mensualidades extends RepositorioEnMemoria<Mensualidad>
            implements MensualidadRepository {

        public Mensualidades() {
            super(Mensualidad::getId, Mensualidad::setId);
        }

        @Override
        public void delete(Mensualidad entidad) {
            if (entidad != null && entidad.getId() != null) {
                datos.remove(entidad.getId());
            }
        }

        @Override
        public Optional<Mensualidad> findByAlumno_IdAndAnioAndMes(
                Long alumnoId, Integer anio, Integer mes) {
            return datos.values().stream()
                    .filter(m -> m.getAlumno() != null
                            && Objects.equals(m.getAlumno().getId(), alumnoId)
                            && Objects.equals(m.getAnio(), anio)
                            && Objects.equals(m.getMes(), mes))
                    .findFirst();
        }

        @Override
        public List<Mensualidad> findByAlumno_IdOrderByAnioDescMesDesc(Long alumnoId) {
            return datos.values().stream()
                    .filter(m -> m.getAlumno() != null
                            && Objects.equals(m.getAlumno().getId(), alumnoId))
                    .sorted(Comparator.comparing(Mensualidad::getAnio).reversed()
                            .thenComparing(Comparator.comparing(Mensualidad::getMes).reversed()))
                    .toList();
        }

        @Override
        public List<Mensualidad> findByEstadoAndFechaVencimientoBefore(
                EstadoMensualidad estado, LocalDate fecha) {
            return datos.values().stream()
                    .filter(m -> m.getEstado() == estado
                            && m.getFechaVencimiento() != null
                            && m.getFechaVencimiento().isBefore(fecha))
                    .toList();
        }

        @Override
        public List<Mensualidad> findByAnioAndMesOrderByAlumno_Persona_ApellidosAsc(
                Integer anio, Integer mes) {
            return datos.values().stream()
                    .filter(m -> Objects.equals(m.getAnio(), anio)
                            && Objects.equals(m.getMes(), mes))
                    .sorted(Comparator.comparing(m -> m.getAlumno().getPersona().getApellidos()))
                    .toList();
        }

        @Override
        public Optional<Mensualidad> findByIdConBloqueo(Long id) {
            return findById(id);
        }

        @Override
        public List<Integer> findAniosDisponibles() {
            return datos.values().stream()
                    .map(Mensualidad::getAnio)
                    .filter(Objects::nonNull)
                    .distinct()
                    .sorted(Comparator.reverseOrder())
                    .toList();
        }

        @Override
        public List<Long> findAlumnoIdsPorPeriodo(Integer anio, Integer mes) {
            return datos.values().stream()
                    .filter(m -> Objects.equals(m.getAnio(), anio)
                            && Objects.equals(m.getMes(), mes)
                            && m.getAlumno() != null)
                    .map(m -> m.getAlumno().getId())
                    .toList();
        }

        @Override
        public List<Mensualidad> findByAlumno_IdInAndAnioAndMes(
                Collection<Long> alumnoIds, Integer anio, Integer mes) {
            return datos.values().stream()
                    .filter(m -> m.getAlumno() != null
                            && alumnoIds.contains(m.getAlumno().getId())
                            && Objects.equals(m.getAnio(), anio)
                            && Objects.equals(m.getMes(), mes))
                    .toList();
        }

        @Override
        public Page<Mensualidad> buscarPendientesPaginado(
                Integer anio, Integer mes, Collection<EstadoMensualidad> estados, String q, Pageable pageable) {
            List<Mensualidad> filtradas = datos.values().stream()
                    .filter(m -> Objects.equals(m.getAnio(), anio))
                    .filter(m -> mes == 0 || Objects.equals(m.getMes(), mes))
                    .filter(m -> estados.contains(m.getEstado()))
                    .filter(m -> coincideBusqueda(m.getAlumno().getPersona(), q))
                    .sorted(Comparator
                            .comparing((Mensualidad m) -> m.getEstado() == EstadoMensualidad.VENCIDA ? 0 : 1)
                            .thenComparing(Mensualidad::getFechaVencimiento)
                            .thenComparing(m -> m.getAlumno().getPersona().getApellidos()))
                    .toList();
            return paginar(filtradas, pageable);
        }

        @Override
        public List<Mensualidad> buscarPendientesParaSelector(
                Integer anio, Integer mes, Collection<EstadoMensualidad> estados) {
            return datos.values().stream()
                    .filter(m -> Objects.equals(m.getAnio(), anio))
                    .filter(m -> mes == 0 || Objects.equals(m.getMes(), mes))
                    .filter(m -> estados.contains(m.getEstado()))
                    .sorted(Comparator.comparing(Mensualidad::getMes)
                            .thenComparing(m -> m.getAlumno().getPersona().getApellidos()))
                    .toList();
        }

        @Override
        public long contarPorPeriodoYEstado(Integer anio, Integer mes, EstadoMensualidad estado) {
            return datos.values().stream()
                    .filter(m -> Objects.equals(m.getAnio(), anio))
                    .filter(m -> mes == 0 || Objects.equals(m.getMes(), mes))
                    .filter(m -> m.getEstado() == estado)
                    .count();
        }

        @Override
        public long contarPorPeriodoYEstados(Integer anio, Integer mes, Collection<EstadoMensualidad> estados) {
            return datos.values().stream()
                    .filter(m -> Objects.equals(m.getAnio(), anio))
                    .filter(m -> mes == 0 || Objects.equals(m.getMes(), mes))
                    .filter(m -> estados.contains(m.getEstado()))
                    .count();
        }

        @Override
        public BigDecimal sumarMontoPorPeriodoYEstado(Integer anio, Integer mes, EstadoMensualidad estado) {
            return datos.values().stream()
                    .filter(m -> Objects.equals(m.getAnio(), anio))
                    .filter(m -> mes == 0 || Objects.equals(m.getMes(), mes))
                    .filter(m -> m.getEstado() == estado && m.getMonto() != null)
                    .map(Mensualidad::getMonto)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        @Override
        public BigDecimal sumarMontoPorPeriodoYEstados(Integer anio, Integer mes, Collection<EstadoMensualidad> estados) {
            return datos.values().stream()
                    .filter(m -> Objects.equals(m.getAnio(), anio))
                    .filter(m -> mes == 0 || Objects.equals(m.getMes(), mes))
                    .filter(m -> estados.contains(m.getEstado()) && m.getMonto() != null)
                    .map(Mensualidad::getMonto)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }
    }

    public static class PagosMensualidad extends RepositorioEnMemoria<Pago>
            implements PagoMensualidadRepository {

        public PagosMensualidad() {
            super(Pago::getId, Pago::setId);
        }

        @Override
        public List<Pago> findByMensualidad_IdAndEstado(Long mensualidadId, EstadoPago estado) {
            return datos.values().stream()
                    .filter(p -> p.getMensualidad() != null
                            && Objects.equals(p.getMensualidad().getId(), mensualidadId)
                            && p.getEstado() == estado)
                    .toList();
        }

        @Override
        public boolean existsByMensualidad_Id(Long mensualidadId) {
            return datos.values().stream()
                    .anyMatch(p -> p.getMensualidad() != null
                            && Objects.equals(p.getMensualidad().getId(), mensualidadId));
        }

        @Override
        public List<Pago> findByMensualidad_AnioAndMensualidad_MesAndTipoPagoAndEstadoOrderByFechaPagoDesc(
                Integer anio, Integer mes, TipoPago tipoPago, EstadoPago estado) {
            return datos.values().stream()
                    .filter(p -> p.getMensualidad() != null
                            && Objects.equals(p.getMensualidad().getAnio(), anio)
                            && Objects.equals(p.getMensualidad().getMes(), mes)
                            && p.getTipoPago() == tipoPago
                            && p.getEstado() == estado)
                    .sorted(Comparator.comparing(Pago::getFechaPago).reversed())
                    .toList();
        }

        @Override
        public Page<Pago> buscarPagosPaginado(
                Integer anio, Integer mes, TipoPago tipoPago, EstadoPago estado, String q, Pageable pageable) {
            List<Pago> filtrados = datos.values().stream()
                    .filter(p -> p.getMensualidad() != null)
                    .filter(p -> p.getTipoPago() == tipoPago && p.getEstado() == estado)
                    .filter(p -> Objects.equals(p.getMensualidad().getAnio(), anio))
                    .filter(p -> mes == 0 || Objects.equals(p.getMensualidad().getMes(), mes))
                    .filter(p -> coincideBusqueda(p.getAlumno().getPersona(), q))
                    .sorted(Comparator.comparing(Pago::getFechaPago).reversed())
                    .toList();
            return paginar(filtrados, pageable);
        }

        @Override
        public Optional<Pago> findByIdConBloqueo(Long id) {
            return findById(id);
        }
    }

    public static class MatriculasModulo extends RepositorioEnMemoria<Matricula>
            implements MatriculaAsistenciaRepository, MatriculaRepository {

        public MatriculasModulo() {
            super(Matricula::getId, Matricula::setId);
        }

        @Override
        public List<Alumno> findAlumnosActivosConMatriculaActiva(
                EstadoMatricula estadoMatricula, EstadoAlumno estadoAlumno) {
            Map<Long, Alumno> unicos = new LinkedHashMap<>();
            for (Matricula m : datos.values()) {
                if (m.getEstado() == estadoMatricula
                        && m.getAlumno() != null
                        && m.getAlumno().getEstado() == estadoAlumno) {
                    unicos.putIfAbsent(m.getAlumno().getId(), m.getAlumno());
                }
            }
            return List.copyOf(unicos.values());
        }

        @Override
        public List<Matricula> findByAlumno_IdAndEstado(Long alumnoId, EstadoMatricula estado) {
            return datos.values().stream()
                    .filter(m -> m.getAlumno() != null
                            && Objects.equals(m.getAlumno().getId(), alumnoId)
                            && m.getEstado() == estado)
                    .toList();
        }

        @Override
        public List<Matricula> findByGrupo_IdAndEstado(Long grupoId, EstadoMatricula estado) {
            return datos.values().stream()
                    .filter(m -> m.getGrupo() != null
                            && Objects.equals(m.getGrupo().getId(), grupoId)
                            && m.getEstado() == estado)
                    .toList();
        }

        @Override
        public long countByGrupo_IdAndEstado(Long grupoId, EstadoMatricula estado) {
            return findByGrupo_IdAndEstado(grupoId, estado).size();
        }

        @Override
        public boolean existsByAlumno_IdAndGrupo_IdAndEstado(
                Long alumnoId, Long grupoId, EstadoMatricula estado) {
            return datos.values().stream()
                    .anyMatch(m -> m.getAlumno() != null
                            && m.getGrupo() != null
                            && Objects.equals(m.getAlumno().getId(), alumnoId)
                            && Objects.equals(m.getGrupo().getId(), grupoId)
                            && m.getEstado() == estado);
        }

        @Override
        public List<Matricula> buscarParaListado(
                String busqueda, Long categoriaId, Long grupoId, EstadoMatricula estado) {
            return findAll();
        }
    }

    public static class TarifasModulo extends RepositorioEnMemoria<Tarifa>
            implements TarifaRepository {

        public TarifasModulo() {
            super(Tarifa::getId, Tarifa::setId);
        }

        @Override
        public List<Tarifa> findByTipoPagoAndActivoTrue(TipoPago tipoPago) {
            return datos.values().stream()
                    .filter(t -> t.getTipoPago() == tipoPago && Boolean.TRUE.equals(t.getActivo()))
                    .toList();
        }
    }

    public static class HorariosModulo extends RepositorioEnMemoria<Horario>
            implements HorarioRepository {

        public HorariosModulo() {
            super(Horario::getId, Horario::setId);
        }

        @Override
        public List<Horario> findByGrupo_Id(Long grupoId) {
            return datos.values().stream()
                    .filter(h -> h.getGrupo() != null && Objects.equals(h.getGrupo().getId(), grupoId))
                    .toList();
        }

        @Override
        public Optional<Horario> findByIdConBloqueo(Long id) {
            return findById(id);
        }

        @Override
        public List<Horario> findByGrupo_ActivoTrueOrderByGrupo_NombreAscDiaSemanaAscHoraInicioAsc() {
            return findActivosConDetalle();
        }

        @Override
        public long contarCrucesInstructor(Long instructorId, DiaSemana dia, LocalTime inicio, LocalTime fin) {
            return 0;
        }

        @Override
        public List<Horario> findActivosConDetalle() {
            return datos.values().stream()
                    .filter(h -> h.getGrupo() != null && Boolean.TRUE.equals(h.getGrupo().getActivo()))
                    .sorted(Comparator
                            .comparing((Horario h) -> h.getGrupo().getNombre())
                            .thenComparing(Horario::getDiaSemana)
                            .thenComparing(Horario::getHoraInicio))
                    .toList();
        }

        @Override
        public List<Horario> findActivosPorGrupoConDetalle(Long grupoId) {
            return datos.values().stream()
                    .filter(h -> h.getGrupo() != null
                            && Boolean.TRUE.equals(h.getGrupo().getActivo())
                            && Objects.equals(h.getGrupo().getId(), grupoId))
                    .sorted(Comparator
                            .comparing(Horario::getDiaSemana)
                            .thenComparing(Horario::getHoraInicio))
                    .toList();
        }

        @Override
        public long contarCrucesInstructorEnPeriodo(
                Long instructorId,
                DiaSemana dia,
                LocalTime horaInicio,
                LocalTime horaFin,
                LocalDate fechaInicio,
                LocalDate fechaFin) {

            return datos.values().stream()
                    .filter(h -> coincideHorarioYPeriodo(
                            h, dia, horaInicio, horaFin,
                            fechaInicio, fechaFin))
                    .filter(h -> h.getGrupo().getInstructor() != null
                            && Objects.equals(
                                    h.getGrupo().getInstructor().getId(),
                                    instructorId))
                    .count();
        }

        @Override
        public long contarCrucesAulaEnPeriodo(
                Long aulaId,
                DiaSemana dia,
                LocalTime horaInicio,
                LocalTime horaFin,
                LocalDate fechaInicio,
                LocalDate fechaFin) {

            return datos.values().stream()
                    .filter(h -> coincideHorarioYPeriodo(
                            h, dia, horaInicio, horaFin,
                            fechaInicio, fechaFin))
                    .filter(h -> h.getAula() != null
                            && Objects.equals(h.getAula().getId(), aulaId))
                    .count();
        }

        private boolean coincideHorarioYPeriodo(
                Horario horario,
                DiaSemana dia,
                LocalTime horaInicio,
                LocalTime horaFin,
                LocalDate fechaInicio,
                LocalDate fechaFin) {

            var grupo = horario.getGrupo();

            return grupo != null
                    && Boolean.TRUE.equals(grupo.getActivo())
                    && horario.getDiaSemana() == dia
                    && horario.getHoraInicio().isBefore(horaFin)
                    && horario.getHoraFin().isAfter(horaInicio)
                    && (grupo.getFechaInicio() == null
                    || !grupo.getFechaInicio().isAfter(fechaFin))
                    && (grupo.getFechaFin() == null
                    || !grupo.getFechaFin().isBefore(fechaInicio));
        }
    }

    public static class SesionesModulo extends RepositorioEnMemoria<SesionClase>
            implements SesionClaseRepository {

        public SesionesModulo() {
            super(SesionClase::getId, SesionClase::setId);
        }

        @Override
        public List<SesionClase> findByFecha(LocalDate fecha) {
            return datos.values().stream()
                    .filter(s -> Objects.equals(s.getFecha(), fecha))
                    .toList();
        }

        @Override
        public List<SesionClase> findByHorario_IdAndFecha(Long horarioId, LocalDate fecha) {
            return datos.values().stream()
                    .filter(s -> s.getHorario() != null
                            && Objects.equals(s.getHorario().getId(), horarioId)
                            && Objects.equals(s.getFecha(), fecha))
                    .toList();
        }

        @Override
        public List<SesionClase> findByHorario_Grupo_IdAndFechaOrderByHoraInicioAsc(
                Long grupoId, LocalDate fecha) {
            return datos.values().stream()
                    .filter(s -> s.getHorario() != null
                            && s.getHorario().getGrupo() != null
                            && Objects.equals(s.getHorario().getGrupo().getId(), grupoId)
                            && Objects.equals(s.getFecha(), fecha))
                    .sorted(Comparator.comparing(SesionClase::getHoraInicio))
                    .toList();
        }

        @Override
        public Optional<SesionClase> findByIdConBloqueo(Long id) {
            return findById(id);
        }

        @Override
        public Optional<SesionClase> buscarParaPantalla(Long id) {
            return findById(id);
        }

        @Override
        public List<SesionClase> findByHorario_Grupo_IdAndFechaBetween(
                Long grupoId, LocalDate desde, LocalDate hasta) {
            return datos.values().stream()
                    .filter(s -> s.getHorario() != null
                            && s.getHorario().getGrupo() != null
                            && Objects.equals(s.getHorario().getGrupo().getId(), grupoId)
                            && s.getFecha() != null
                            && !s.getFecha().isBefore(desde)
                            && !s.getFecha().isAfter(hasta))
                    .toList();
        }
    }

    public static class AsistenciasModulo extends RepositorioEnMemoria<Asistencia>
            implements AsistenciaRepository, AsistenciaConsultaRepository {

        public AsistenciasModulo() {
            super(Asistencia::getId, Asistencia::setId);
        }

        @Override
        public Optional<Asistencia> findBySesion_IdAndAlumno_Id(Long sesionId, Long alumnoId) {
            return datos.values().stream()
                    .filter(a -> a.getSesion() != null
                            && a.getAlumno() != null
                            && Objects.equals(a.getSesion().getId(), sesionId)
                            && Objects.equals(a.getAlumno().getId(), alumnoId))
                    .findFirst();
        }

        @Override
        public List<Asistencia> findBySesion_Id(Long sesionId) {
            return datos.values().stream()
                    .filter(a -> a.getSesion() != null && Objects.equals(a.getSesion().getId(), sesionId))
                    .toList();
        }

        @Override
        public List<Asistencia> findByAlumno_IdOrderByFechaRegistroDesc(Long alumnoId) {
            return datos.values().stream()
                    .filter(a -> a.getAlumno() != null && Objects.equals(a.getAlumno().getId(), alumnoId))
                    .sorted(Comparator.comparing(Asistencia::getFechaRegistro).reversed())
                    .toList();
        }

        @Override
        public List<Asistencia> findConAlumnoPorSesion(Long sesionId) {
            return findBySesion_Id(sesionId);
        }

        @Override
        public List<Long> findSesionIdsConAsistencia(Collection<Long> sesionIds) {
            return datos.values().stream()
                    .filter(a -> a.getSesion() != null && sesionIds.contains(a.getSesion().getId()))
                    .map(a -> a.getSesion().getId())
                    .distinct()
                    .toList();
        }
    }

    public static class UsuariosModulo extends RepositorioEnMemoria<Usuario>
            implements UsuarioRepository {

        public UsuariosModulo() {
            super(Usuario::getId, (u, id) -> {
            });
        }

        @Override
        public void agregar(Usuario entidad) {
            Long clave = entidad.getId() != null
                    ? entidad.getId()
                    : datos.keySet().stream().max(Comparator.naturalOrder()).orElse(0L) + 1;
            datos.put(clave, entidad);
        }

        @Override
        public Optional<Usuario> findByNombreUsuario(String nombreUsuario) {
            return datos.values().stream()
                    .filter(u -> Objects.equals(u.getNombreUsuario(), nombreUsuario))
                    .findFirst();
        }
    }

    public static class InstructoresModulo extends RepositorioEnMemoria<Instructor>
            implements InstructorRepository {

        public InstructoresModulo() {
            super(Instructor::getId, Instructor::setId);
        }

        @Override
        public List<Instructor> findAllByOrderByPersona_ApellidosAsc() {
            return datos.values().stream()
                    .sorted(Comparator.comparing(i -> i.getPersona().getApellidos()))
                    .toList();
        }

        @Override
        public Optional<Instructor> findByIdConBloqueo(Long id) {
            return findById(id);
        }
    }
}
