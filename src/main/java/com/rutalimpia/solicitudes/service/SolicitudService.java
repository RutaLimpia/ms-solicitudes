package com.rutalimpia.solicitudes.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rutalimpia.solicitudes.dto.SolicitudRequest;
import com.rutalimpia.solicitudes.model.Solicitud;
import com.rutalimpia.solicitudes.repository.SolicitudRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class SolicitudService {

    private static final String PENDIENTE = "PENDIENTE";
    private static final String CANCELADA = "CANCELADA";
    private static final Set<String> ESTADOS =
            Set.of(PENDIENTE, "ASIGNADA", "REALIZADA", "NO_REALIZADA", CANCELADA);

    private final SolicitudRepository repository;
    private final SqsPublisher sqsPublisher;
    private final ObjectMapper mapper = new ObjectMapper();

    public SolicitudService(SolicitudRepository repository, SqsPublisher sqsPublisher) {
        this.repository = repository;
        this.sqsPublisher = sqsPublisher;
    }

    // usuarioId viene del gateway (authorizer), nunca del body.
    public Solicitud crear(Long usuarioId, SolicitudRequest request) {
        validar(request);
        Solicitud solicitud = new Solicitud();
        solicitud.setVecinoId(usuarioId);
        solicitud.setDireccion(request.direccion());
        solicitud.setTipoResiduo(request.tipoResiduo());
        solicitud.setHorarioPreferido(request.horarioPreferido());
        solicitud.setFolio("RL-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        solicitud.setEstado(PENDIENTE);
        solicitud.setFechaCreacion(LocalDateTime.now());

        Solicitud guardada = repository.save(solicitud);

        // Se encola para asignación asíncrona de camión (no bloquea al vecino).
        // El mensaje lo serializa Jackson: direcciones con comillas no rompen el JSON.
        Map<String, Object> mensaje = new HashMap<>();
        mensaje.put("solicitudId", guardada.getId());
        mensaje.put("folio", guardada.getFolio());
        mensaje.put("direccion", guardada.getDireccion());
        mensaje.put("tipoResiduo", guardada.getTipoResiduo());
        try {
            sqsPublisher.publicar(aJson(mensaje));
        } catch (RuntimeException e) {
            // Sin cola no hay asignación. Se borra para que el reintento del vecino no duplique la solicitud.
            repository.delete(guardada);
            throw new ServicioNoDisponibleException("No se pudo encolar la solicitud", e);
        }

        return guardada;
    }

    private void validar(SolicitudRequest request) {
        if (blanco(request.direccion()) || blanco(request.tipoResiduo()) || blanco(request.horarioPreferido())) {
            throw new IllegalArgumentException("Dirección, tipo de residuo y horario son obligatorios");
        }
    }

    private static boolean blanco(String texto) {
        return texto == null || texto.isBlank();
    }

    // Interno: la Lambda de asignación lo consulta antes de asignar (idempotencia).
    public Optional<String> estadoDe(Long id) {
        return repository.findById(id).map(Solicitud::getEstado);
    }

    public List<Solicitud> listar(Long usuarioId) {
        return repository.findByVecinoId(usuarioId);
    }

    // Vacío si no existe o pertenece a otro vecino (no se revela que existe).
    public Optional<Solicitud> obtener(Long id, Long usuarioId) {
        return repository.findById(id).filter(s -> usuarioId.equals(s.getVecinoId()));
    }

    // Borrado lógico: la fila se conserva con estado CANCELADA. Repetir la cancelación no hace nada.
    // Vacío si no existe o pertenece a otro vecino (mismo criterio que obtener).
    @Transactional
    public Optional<Solicitud> cancelar(Long id, Long usuarioId) {
        return repository.buscarParaActualizar(id)
                .filter(s -> usuarioId.equals(s.getVecinoId()))
                .map(s -> {
                    if (CANCELADA.equals(s.getEstado())) {
                        return s;
                    }
                    if (!PENDIENTE.equals(s.getEstado())) {
                        throw new EstadoConflictoException(
                                "La solicitud ya no se puede cancelar: su estado es " + s.getEstado());
                    }
                    s.setEstado(CANCELADA);
                    return repository.save(s);
                });
    }

    // Interno: lo invocan la Lambda de asignación y Rutas. Vacío si la solicitud no existe.
    // CANCELADA es definitivo: si el vecino canceló antes, no se sobrescribe.
    @Transactional
    public Optional<Solicitud> actualizarEstado(Long id, String estado) {
        if (!ESTADOS.contains(estado)) {
            throw new IllegalArgumentException("Estado inválido: " + estado);
        }
        return repository.buscarParaActualizar(id).map(s -> {
            if (CANCELADA.equals(s.getEstado())) {
                throw new EstadoConflictoException("La solicitud está CANCELADA: su estado no se puede cambiar");
            }
            s.setEstado(estado);
            return repository.save(s);
        });
    }

    private String aJson(Map<String, Object> mensaje) {
        try {
            return mapper.writeValueAsString(mensaje);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo serializar el mensaje SQS", e);
        }
    }
}
