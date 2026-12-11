package com.rutalimpia.solicitudes.repository;

import com.rutalimpia.solicitudes.model.Solicitud;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SolicitudRepository extends JpaRepository<Solicitud, Long> {
    List<Solicitud> findByVecinoId(Long vecinoId);

    // SELECT ... FOR UPDATE: bloquea la fila hasta el fin de la transacción. La cancelación del vecino y
    // la asignación de la Lambda se ejecutan así una después de la otra, sin pisarse.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Solicitud s where s.id = :id")
    Optional<Solicitud> buscarParaActualizar(@Param("id") Long id);
}
