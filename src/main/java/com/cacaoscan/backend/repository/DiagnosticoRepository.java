package com.cacaoscan.backend.repository;

import com.cacaoscan.backend.model.Diagnostico;
import com.cacaoscan.backend.model.Usuario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface DiagnosticoRepository extends JpaRepository<Diagnostico, UUID> {
    org.springframework.data.domain.Page<Diagnostico> findByUsuario(Usuario usuario, org.springframework.data.domain.Pageable pageable);
    List<Diagnostico> findTop5ByUsuarioOrderByCreatedAtDesc(Usuario usuario);

    @Query("SELECT COUNT(d) FROM Diagnostico d WHERE d.usuario.id = :usuarioId")
    long countByUsuarioId(@Param("usuarioId") UUID usuarioId);

    @Query("SELECT COUNT(d) FROM Diagnostico d WHERE d.usuario.id = :usuarioId AND d.tieneEnfermedad = false")
    long countSanasByUsuarioId(@Param("usuarioId") UUID usuarioId);

    @Query("SELECT COUNT(d) FROM Diagnostico d WHERE d.usuario.id = :usuarioId AND d.tieneEnfermedad = true AND (d.codigoClase IN ('monilia_m2', 'monilia_m3') OR d.severidad LIKE '%Alta%' OR d.severidad LIKE '%ALTA%')")
    long countAlertasActivasByUsuarioId(@Param("usuarioId") UUID usuarioId);

    java.util.Optional<Diagnostico> findFirstByUsuarioOrderByCreatedAtDesc(Usuario usuario);

    java.util.Optional<Diagnostico> findByUsuarioIdAndClaveCliente(UUID usuarioId, UUID claveCliente);

    java.util.Optional<Diagnostico> findFirstByImagenUrlEndingWith(String suffix);

    List<Diagnostico> findTop10ByTieneEnfermedadTrueOrderByCreatedAtDesc();

    long countByTieneEnfermedadTrue();

    @Query("SELECT COUNT(d) FROM Diagnostico d WHERE d.tieneEnfermedad = true AND (d.codigoClase IN ('monilia_m2', 'monilia_m3') OR d.severidad LIKE '%Alta%' OR d.severidad LIKE '%ALTA%')")
    long countAlertasTotales();

    // Consultas con alcance restringido al agrónomo (fincas asignadas)
    @Query("SELECT d FROM Diagnostico d WHERE d.usuario IN (SELECT DISTINCT af.finca.usuario FROM AgronomoFinca af WHERE af.agronomo = :agronomo AND af.activa = true AND af.finca.activa = true) AND d.tieneEnfermedad = true ORDER BY d.createdAt DESC")
    List<Diagnostico> findTop10PendientesByAgronomo(@Param("agronomo") Usuario agronomo, org.springframework.data.domain.Pageable pageable);

    @Query("SELECT COUNT(d) FROM Diagnostico d WHERE d.usuario IN (SELECT DISTINCT af.finca.usuario FROM AgronomoFinca af WHERE af.agronomo = :agronomo AND af.activa = true AND af.finca.activa = true) AND d.tieneEnfermedad = true")
    long countPendientesByAgronomo(@Param("agronomo") Usuario agronomo);

    @Query("SELECT COUNT(d) FROM Diagnostico d WHERE d.usuario IN (SELECT DISTINCT af.finca.usuario FROM AgronomoFinca af WHERE af.agronomo = :agronomo AND af.activa = true AND af.finca.activa = true) AND d.tieneEnfermedad = true AND (d.codigoClase IN ('monilia_m2', 'monilia_m3') OR d.severidad LIKE '%Alta%' OR d.severidad LIKE '%ALTA%')")
    long countAlertasByAgronomo(@Param("agronomo") Usuario agronomo);
}
