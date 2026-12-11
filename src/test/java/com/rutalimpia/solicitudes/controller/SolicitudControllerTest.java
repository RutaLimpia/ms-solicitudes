package com.rutalimpia.solicitudes.controller;

import com.rutalimpia.solicitudes.model.Solicitud;
import com.rutalimpia.solicitudes.repository.SolicitudRepository;
import com.rutalimpia.solicitudes.service.SolicitudService;
import com.rutalimpia.solicitudes.service.SqsPublisher;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Controller y servicio reales; repositorio y cola simulados.
@WebMvcTest(SolicitudController.class)
@Import(SolicitudService.class)
class SolicitudControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean SolicitudRepository repository;
    @MockitoBean SqsPublisher sqsPublisher;

    // Solicitud 6, del vecino 1.
    private Solicitud solicitudEn(String estado) {
        Solicitud s = new Solicitud();
        s.setId(6L);
        s.setVecinoId(1L);
        s.setEstado(estado);
        when(repository.findById(6L)).thenReturn(Optional.of(s));
        when(repository.buscarParaActualizar(6L)).thenReturn(Optional.of(s));
        when(repository.save(any(Solicitud.class))).thenAnswer(inv -> inv.getArgument(0));
        return s;
    }

    private ResultActions cancelar(long id, long usuarioId) throws Exception {
        return mvc.perform(delete("/v1/solicitudes/" + id).header("X-Usuario-Id", usuarioId));
    }

    @Test
    void cancelarPendienteResponde204YQuedaCancelada() throws Exception {
        solicitudEn("PENDIENTE");

        cancelar(6, 1).andExpect(status().isNoContent()).andExpect(content().string(""));

        mvc.perform(get("/v1/solicitudes/6").header("X-Usuario-Id", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CANCELADA"));
    }

    @Test
    void cancelarDosVecesResponde204() throws Exception {
        solicitudEn("PENDIENTE");

        cancelar(6, 1).andExpect(status().isNoContent());
        cancelar(6, 1).andExpect(status().isNoContent());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ASIGNADA", "REALIZADA", "NO_REALIZADA"})
    void cancelarFueraDePendienteResponde409(String estado) throws Exception {
        Solicitud s = solicitudEn(estado);

        cancelar(6, 1)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value(containsString("ya no se puede cancelar")));
        assertThat(s.getEstado()).isEqualTo(estado);
    }

    @Test
    void cancelarDeOtroVecinoResponde404() throws Exception {
        Solicitud s = solicitudEn("PENDIENTE");

        cancelar(6, 2).andExpect(status().isNotFound());
        assertThat(s.getEstado()).isEqualTo("PENDIENTE");
    }

    @Test
    void cancelarInexistenteResponde404() throws Exception {
        when(repository.buscarParaActualizar(99L)).thenReturn(Optional.empty());

        cancelar(99, 1).andExpect(status().isNotFound());
    }

    @Test
    void actualizarEstadoDeCanceladaResponde409() throws Exception {
        Solicitud s = solicitudEn("CANCELADA");

        mvc.perform(put("/v1/solicitudes/6/estado")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"estado\":\"ASIGNADA\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").exists());
        assertThat(s.getEstado()).isEqualTo("CANCELADA");
    }
}
