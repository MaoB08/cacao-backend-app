package com.cacaoscan.backend.repository;

import com.cacaoscan.backend.model.Notificacion;
import com.cacaoscan.backend.model.Usuario;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface NotificacionRepository extends JpaRepository<Notificacion, UUID> {

    Page<Notificacion> findByUsuarioOrderByCreatedAtDesc(Usuario usuario, Pageable pageable);

    long countByUsuarioAndLeidaFalse(Usuario usuario);

    Optional<Notificacion> findByIdAndUsuario(UUID id, Usuario usuario);

    @Modifying
    @Query("UPDATE Notificacion n SET n.leida = true WHERE n.usuario = :usuario AND n.leida = false")
    int marcarTodasLeidas(@Param("usuario") Usuario usuario);
}
