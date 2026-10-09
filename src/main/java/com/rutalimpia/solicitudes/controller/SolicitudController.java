package com.rutalimpia.solicitudes.controller;

import com.rutalimpia.solicitudes.model.Solicitud;
import com.rutalimpia.solicitudes.repository.SolicitudRepository;
import com.rutalimpia.solicitudes.service.SqsPublisher;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/solicitudes")
public class SolicitudController {

    private final SolicitudRepository repository;
    private final SqsPublisher sqsPublisher;

    public SolicitudController(SolicitudRepository repository, SqsPublisher sqsPublisher) {
        this.repository = repository;
        this.sqsPublisher = sqsPublisher;
    }

    @PostMapping
    public ResponseEntity<?> crear(@RequestBody Solicitud solicitud) {
        solicitud.setFolio("RL-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        solicitud.setEstado("PENDIENTE");
        solicitud.setFechaCreacion(LocalDateTime.now());
        Solicitud guardada = repository.save(solicitud);

        // Se encola para asignación asíncrona de camión (no bloquea al vecino)
        sqsPublisher.publicar("{\"solicitudId\": " + guardada.getId() + ", \"folio\": \"" + guardada.getFolio() + "\"}");

        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                "folio", guardada.getFolio(),
                "estado", guardada.getEstado(),
                "mensaje", "Solicitud recibida, el camión se asignará próximamente"
        ));
    }

    @GetMapping
    public List<Solicitud> listar(@RequestParam(required = false) Long vecinoId) {
        return vecinoId != null ? repository.findByVecinoId(vecinoId) : repository.findAll();
    }

    @GetMapping("/{id}")
    public ResponseEntity<Solicitud> obtener(@PathVariable Long id) {
        return repository.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }
}
