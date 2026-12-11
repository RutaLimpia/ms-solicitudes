package com.rutalimpia.solicitudes.controller;

import com.rutalimpia.solicitudes.dto.SolicitudRequest;
import com.rutalimpia.solicitudes.model.Solicitud;
import com.rutalimpia.solicitudes.service.EstadoConflictoException;
import com.rutalimpia.solicitudes.service.ServicioNoDisponibleException;
import com.rutalimpia.solicitudes.service.SolicitudService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

// X-Usuario-Id lo pone API Gateway a partir del JWT validado por el authorizer.
@RestController
@RequestMapping("/v1/solicitudes")
public class SolicitudController {

    private final SolicitudService service;

    public SolicitudController(SolicitudService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<?> crear(@RequestHeader("X-Usuario-Id") Long usuarioId,
                                   @RequestBody SolicitudRequest request) {
        Solicitud guardada = service.crear(usuarioId, request);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                "folio", guardada.getFolio(),
                "estado", guardada.getEstado(),
                "mensaje", "Solicitud recibida, el camión se asignará próximamente"
        ));
    }

    @GetMapping
    public List<Solicitud> listar(@RequestHeader("X-Usuario-Id") Long usuarioId) {
        return service.listar(usuarioId);
    }

    @GetMapping("/{id}")
    public ResponseEntity<Solicitud> obtener(@RequestHeader("X-Usuario-Id") Long usuarioId,
                                             @PathVariable Long id) {
        return service.obtener(id, usuarioId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    // Borrado lógico: la solicitud queda CANCELADA. 409 si ya fue asignada o atendida.
    @DeleteMapping("/{id}")
    public ResponseEntity<?> cancelar(@RequestHeader("X-Usuario-Id") Long usuarioId,
                                      @PathVariable Long id) {
        return service.cancelar(id, usuarioId)
                .map(s -> ResponseEntity.noContent().build())
                .orElse(ResponseEntity.notFound().build());
    }

    // Interno: lo invocan la Lambda de asignación y Rutas. 409 si el vecino ya la canceló.
    @PutMapping("/{id}/estado")
    public ResponseEntity<?> actualizarEstado(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return service.actualizarEstado(id, body.get("estado"))
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    // Interno: la Lambda de asignación consulta el estado antes de asignar.
    @GetMapping("/{id}/estado")
    public ResponseEntity<?> estado(@PathVariable Long id) {
        return service.estadoDe(id)
                .<ResponseEntity<?>>map(e -> ResponseEntity.ok(Map.of("estado", e)))
                .orElse(ResponseEntity.notFound().build());
    }

    @ExceptionHandler(ServicioNoDisponibleException.class)
    public ResponseEntity<Map<String, String>> noDisponible(ServicioNoDisponibleException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(EstadoConflictoException.class)
    public ResponseEntity<Map<String, String>> estadoEnConflicto(EstadoConflictoException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> estadoInvalido(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }
}
