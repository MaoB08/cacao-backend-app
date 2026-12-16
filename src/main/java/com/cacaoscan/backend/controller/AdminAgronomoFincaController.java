package com.cacaoscan.backend.controller;

import com.cacaoscan.backend.service.AgronomoFincaService;
import com.cacaoscan.backend.service.AgronomoFincaService.AsignacionFincaResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/asignaciones")
@Tag(name = "Administración", description = "Gestión administrativa de asignaciones agrónomo-finca")
public class AdminAgronomoFincaController {

    private final AgronomoFincaService agronomoFincaService;

    public AdminAgronomoFincaController(AgronomoFincaService agronomoFincaService) {
        this.agronomoFincaService = agronomoFincaService;
    }

    @PostMapping
    @Operation(summary = "Asignar finca a agrónomo",
               description = "Crea o reactiva una asignación agrónomo-finca auditando quién realiza el cambio")
    public ResponseEntity<AsignacionFincaResponse> asignarFinca(
            @Valid @RequestBody AsignarFincaRequest request,
            Principal principal) {
        validarPrincipal(principal);
        AsignacionFincaResponse response = agronomoFincaService.asignarFinca(
                request.getAgronomoId(), request.getFincaId(), principal.getName());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PatchMapping("/{id}/desactivar")
    @Operation(summary = "Desactivar asignación agrónomo-finca",
               description = "Desactiva el acceso del agrónomo a la finca indicada conservando registro de auditoría")
    public ResponseEntity<AsignacionFincaResponse> desactivarAsignacion(
            @PathVariable UUID id,
            Principal principal) {
        validarPrincipal(principal);
        return ResponseEntity.ok(agronomoFincaService.desactivarAsignacion(id, principal.getName()));
    }

    @GetMapping
    @Operation(summary = "Listar asignaciones agrónomo-finca",
               description = "Consulta asignaciones administrativas con filtros opcionales")
    public ResponseEntity<List<AsignacionFincaResponse>> listarAsignaciones(
            @RequestParam(required = false) UUID agronomoId,
            @RequestParam(required = false) UUID fincaId,
            @RequestParam(required = false) Boolean soloActivas,
            Principal principal) {
        validarPrincipal(principal);
        return ResponseEntity.ok(agronomoFincaService.listarAsignaciones(
                agronomoId, fincaId, soloActivas, principal.getName()));
    }

    private void validarPrincipal(Principal principal) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "No autorizado");
        }
    }

    public static class AsignarFincaRequest {
        @NotNull(message = "El identificador del agrónomo es obligatorio")
        private UUID agronomoId;

        @NotNull(message = "El identificador de la finca es obligatorio")
        private UUID fincaId;

        public UUID getAgronomoId() { return agronomoId; }
        public void setAgronomoId(UUID agronomoId) { this.agronomoId = agronomoId; }

        public UUID getFincaId() { return fincaId; }
        public void setFincaId(UUID fincaId) { this.fincaId = fincaId; }
    }
}
