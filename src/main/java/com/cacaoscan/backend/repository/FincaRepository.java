package com.cacaoscan.backend.repository;

import com.cacaoscan.backend.model.Finca;
import com.cacaoscan.backend.model.Usuario;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface FincaRepository extends JpaRepository<Finca, UUID> {

    List<Finca> findByUsuarioAndActivaTrueOrderByCreatedAtDesc(Usuario usuario);

    List<Finca> findByUsuarioOrderByCreatedAtDesc(Usuario usuario);

    /** Serializa los cambios en los lotes de una finca hasta que termine la transacción. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT f FROM Finca f WHERE f.id = :id")
    Optional<Finca> bloquear(@Param("id") UUID id);

    boolean existsByUsuarioAndNombreIgnoreCase(Usuario usuario, String nombre);
}
