package com.rutalimpia.solicitudes.dto;

// Solo campos que el vecino puede enviar. Folio, estado, fecha e id los pone el servicio.
public record SolicitudRequest(
        String direccion,
        String tipoResiduo,
        String horarioPreferido
) {}
