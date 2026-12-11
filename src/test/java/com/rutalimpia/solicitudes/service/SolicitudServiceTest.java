package com.rutalimpia.solicitudes.service;

import com.rutalimpia.solicitudes.dto.SolicitudRequest;
import com.rutalimpia.solicitudes.model.Solicitud;
import com.rutalimpia.solicitudes.repository.SolicitudRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SolicitudServiceTest {

    @Mock SolicitudRepository repository;
    @Mock SqsPublisher sqsPublisher;
    @InjectMocks SolicitudService service;

    @Test
    void crearAsignaFolioEstadoYPublicaEnSqs() {
        when(repository.save(any(Solicitud.class))).thenAnswer(inv -> {
            Solicitud s = inv.getArgument(0);
            s.setId(7L);
            return s;
        });

        Solicitud r = service.crear(1L, new SolicitudRequest("Calle 1", "PLASTICO", "AM"));

        assertThat(r.getFolio()).startsWith("RL-").hasSize(11);
        assertThat(r.getEstado()).isEqualTo("PENDIENTE");
        assertThat(r.getFechaCreacion()).isNotNull();
        assertThat(r.getVecinoId()).isEqualTo(1L);
        verify(sqsPublisher).publicar(contains("\"solicitudId\":7"));
    }

    @Test
    void mensajeSqsEscapaDireccionConComillas() {
        when(repository.save(any(Solicitud.class))).thenAnswer(inv -> {
            Solicitud s = inv.getArgument(0);
            s.setId(8L);
            return s;
        });

        service.crear(1L, new SolicitudRequest("Calle \"Norte\" 1", "VIDRIO", "PM"));

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(sqsPublisher).publicar(captor.capture());
        assertThat(captor.getValue()).contains("Calle \\\"Norte\\\" 1").contains("\"tipoResiduo\":\"VIDRIO\"");
    }

    @Test
    void listarSoloDelUsuario() {
        when(repository.findByVecinoId(1L)).thenReturn(List.of(new Solicitud()));

        assertThat(service.listar(1L)).hasSize(1);
    }

    @Test
    void obtenerDeOtroVecinoDevuelveVacio() {
        Solicitud ajena = new Solicitud();
        ajena.setVecinoId(2L);
        when(repository.findById(5L)).thenReturn(Optional.of(ajena));

        assertThat(service.obtener(5L, 1L)).isEmpty();
        assertThat(service.obtener(5L, 2L)).isPresent();
    }

    @Test
    void actualizarEstadoValidoGuarda() {
        Solicitud s = new Solicitud();
        s.setEstado("PENDIENTE");
        when(repository.buscarParaActualizar(3L)).thenReturn(Optional.of(s));
        when(repository.save(any(Solicitud.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.actualizarEstado(3L, "ASIGNADA").get().getEstado()).isEqualTo("ASIGNADA");
    }

    @Test
    void sinColaSeBorraLaSolicitudYSeAvisa() {
        when(repository.save(any(Solicitud.class))).thenAnswer(inv -> {
            Solicitud s = inv.getArgument(0);
            s.setId(9L);
            return s;
        });
        doThrow(new RuntimeException("sqs caído")).when(sqsPublisher).publicar(anyString());

        assertThatThrownBy(() -> service.crear(1L, new SolicitudRequest("Calle 1", "VIDRIO", "AM")))
                .isInstanceOf(ServicioNoDisponibleException.class);
        verify(repository).delete(any(Solicitud.class));
    }

    @Test
    void direccionVaciaSeRechazaSinGuardar() {
        assertThatThrownBy(() -> service.crear(1L, new SolicitudRequest(" ", "VIDRIO", "AM")))
                .isInstanceOf(IllegalArgumentException.class);
        verify(repository, never()).save(any(Solicitud.class));
    }

    @Test
    void estadoDeDevuelveEstadoActual() {
        Solicitud s = new Solicitud();
        s.setEstado("ASIGNADA");
        when(repository.findById(4L)).thenReturn(Optional.of(s));

        assertThat(service.estadoDe(4L)).contains("ASIGNADA");
    }

    @Test
    void actualizarEstadoInvalidoLanza() {
        assertThatThrownBy(() -> service.actualizarEstado(3L, "INVENTADO"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // Solicitud 6, del vecino 1.
    private Solicitud solicitudEn(String estado) {
        Solicitud s = new Solicitud();
        s.setId(6L);
        s.setVecinoId(1L);
        s.setEstado(estado);
        when(repository.buscarParaActualizar(6L)).thenReturn(Optional.of(s));
        return s;
    }

    @Test
    void cancelarPendienteLaDejaCanceladaSinBorrarla() {
        Solicitud s = solicitudEn("PENDIENTE");
        when(repository.save(any(Solicitud.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.cancelar(6L, 1L)).isPresent();

        assertThat(s.getEstado()).isEqualTo("CANCELADA");
        verify(repository).save(s);
        verify(repository, never()).delete(any(Solicitud.class));
    }

    @Test
    void cancelarDosVecesEsIdempotente() {
        Solicitud s = solicitudEn("PENDIENTE");
        when(repository.save(any(Solicitud.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(service.cancelar(6L, 1L)).isPresent();
        assertThat(service.cancelar(6L, 1L)).isPresent();

        assertThat(s.getEstado()).isEqualTo("CANCELADA");
        verify(repository).save(s); // solo la primera vez
    }

    @ParameterizedTest
    @ValueSource(strings = {"ASIGNADA", "REALIZADA", "NO_REALIZADA"})
    void cancelarFueraDePendienteLanzaConflicto(String estado) {
        Solicitud s = solicitudEn(estado);

        assertThatThrownBy(() -> service.cancelar(6L, 1L))
                .isInstanceOf(EstadoConflictoException.class)
                .hasMessageContaining(estado);
        assertThat(s.getEstado()).isEqualTo(estado);
        verify(repository, never()).save(any(Solicitud.class));
    }

    @Test
    void cancelarDeOtroVecinoDevuelveVacioSinCambiarla() {
        Solicitud s = solicitudEn("PENDIENTE");

        assertThat(service.cancelar(6L, 2L)).isEmpty();
        assertThat(s.getEstado()).isEqualTo("PENDIENTE");
        verify(repository, never()).save(any(Solicitud.class));
    }

    @Test
    void cancelarInexistenteDevuelveVacio() {
        when(repository.buscarParaActualizar(99L)).thenReturn(Optional.empty());

        assertThat(service.cancelar(99L, 1L)).isEmpty();
    }

    @Test
    void actualizarEstadoNoPisaCancelada() {
        Solicitud s = solicitudEn("CANCELADA");

        assertThatThrownBy(() -> service.actualizarEstado(6L, "ASIGNADA"))
                .isInstanceOf(EstadoConflictoException.class);
        assertThat(s.getEstado()).isEqualTo("CANCELADA");
        verify(repository, never()).save(any(Solicitud.class));
    }
}
