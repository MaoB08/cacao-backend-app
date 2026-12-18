package com.cacaoscan.backend.repository;

import com.cacaoscan.backend.model.VentaCacao;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface VentaCacaoRepository extends JpaRepository<VentaCacao, UUID> {

    Page<VentaCacao> findByUsuarioId(UUID usuarioId, Pageable pageable);

    Optional<VentaCacao> findByUsuarioIdAndClaveCliente(UUID usuarioId, UUID claveCliente);

    Optional<VentaCacao> findByIdAndUsuarioId(UUID id, UUID usuarioId);

    @Modifying
    @Query("DELETE FROM VentaCacao v WHERE v.usuario.id = :usuarioId")
    void deleteByUsuarioId(@Param("usuarioId") UUID usuarioId);
}
