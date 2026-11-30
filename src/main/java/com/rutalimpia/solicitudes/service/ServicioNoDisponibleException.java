package com.rutalimpia.solicitudes.service;

// La solicitud no se pudo encolar; se deshizo el guardado y el vecino debe reintentar.
public class ServicioNoDisponibleException extends RuntimeException {
    public ServicioNoDisponibleException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
