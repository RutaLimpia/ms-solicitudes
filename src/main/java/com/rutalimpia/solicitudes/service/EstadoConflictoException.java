package com.rutalimpia.solicitudes.service;

// El estado actual de la solicitud no permite el cambio pedido.
public class EstadoConflictoException extends RuntimeException {
    public EstadoConflictoException(String mensaje) {
        super(mensaje);
    }
}
