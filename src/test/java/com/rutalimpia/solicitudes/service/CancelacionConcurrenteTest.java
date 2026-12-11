package com.rutalimpia.solicitudes.service;

import com.rutalimpia.solicitudes.model.Solicitud;
import com.rutalimpia.solicitudes.repository.SolicitudRepository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Carrera real entre el vecino que cancela y la Lambda que asigna, con JPA y H2 en memoria.
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:concurrencia;MODE=MySQL;LOCK_TIMEOUT=10000",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect"
})
class CancelacionConcurrenteTest {

    @Autowired SolicitudService service;
    @Autowired SolicitudRepository repository;
    @Autowired PlatformTransactionManager transacciones;

    @Test
    void laAsignacionEsperaALaCancelacionYNoLaPisa() {
        Solicitud nueva = new Solicitud();
        nueva.setVecinoId(1L);
        nueva.setEstado("PENDIENTE");
        Long id = repository.save(nueva).getId();

        // La asignación llega cuando la cancelación aún no confirma su transacción.
        CompletableFuture<?> asignacion = new TransactionTemplate(transacciones).execute(tx -> {
            service.cancelar(id, 1L);
            CompletableFuture<?> enCurso =
                    CompletableFuture.runAsync(() -> service.actualizarEstado(id, "ASIGNADA"));
            esperar(500);
            assertThat(enCurso).isNotDone(); // espera el bloqueo de la fila
            return enCurso;
        });

        assertThatThrownBy(() -> asignacion.get(10, TimeUnit.SECONDS))
                .hasCauseInstanceOf(EstadoConflictoException.class);
        assertThat(repository.findById(id).orElseThrow().getEstado()).isEqualTo("CANCELADA");
    }

    private static void esperar(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
