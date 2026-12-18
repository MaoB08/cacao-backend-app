package com.cacaoscan.backend.repository;

import com.cacaoscan.backend.model.Usuario;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface UsuarioRepository extends JpaRepository<Usuario, UUID> {
    Optional<Usuario> findByEmail(String email);
    Optional<Usuario> findByEmailOrTelefono(String email, String telefono);
    /** Serializa las operaciones sobre la agenda de una persona hasta que termine la transacción. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM Usuario u WHERE u.id = :id")
    Optional<Usuario> bloquear(@Param("id") UUID id);

    boolean existsByEmail(String email);
    boolean existsByTelefono(String telefono);

    default Optional<Usuario> findByIdentificador(String identificador) {
        if (identificador == null || identificador.isBlank()) {
            return Optional.empty();
        }
        String clean = identificador.trim();
        return findByEmailOrTelefono(clean.toLowerCase(), clean);
    }
}
