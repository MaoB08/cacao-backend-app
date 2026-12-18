package com.cacaoscan.backend.controller;

import com.cacaoscan.backend.dto.NotificacionResponse;
import com.cacaoscan.backend.service.NotificacionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.cacaoscan.backend.util.Paginacion;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notificaciones")
@Tag(name = "Notificaciones", description = "Bandeja de notificaciones del usuario autenticado")
public class NotificacionController {

    private final NotificacionService notificacionService;

    public NotificacionController(NotificacionService notificacionService) {
        this.notificacionService = notificacionService;
    }

    @GetMapping
    @Operation(summary = "Listar notificaciones", description = "Más recientes primero, paginadas")
    public ResponseEntity<Page<NotificacionResponse>> listar(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Principal principal) {
        return ResponseEntity.ok(notificacionService.listar(principal.getName(),
                Paginacion.de(page, size)));
    }

    @GetMapping("/no-leidas/total")
    @Operation(summary = "Total de notificaciones sin leer")
    public ResponseEntity<Map<String, Long>> totalNoLeidas(Principal principal) {
        return ResponseEntity.ok(Map.of("total", notificacionService.contarNoLeidas(principal.getName())));
    }

    @PatchMapping("/{id}/leida")
    @Operation(summary = "Marcar una notificación como leída")
    public ResponseEntity<NotificacionResponse> marcarLeida(@PathVariable UUID id, Principal principal) {
        return ResponseEntity.ok(notificacionService.marcarLeida(id, principal.getName()));
    }

    @PatchMapping("/leidas")
    @Operation(summary = "Marcar todas las notificaciones como leídas")
    public ResponseEntity<Map<String, Integer>> marcarTodasLeidas(Principal principal) {
        return ResponseEntity.ok(Map.of("actualizadas", notificacionService.marcarTodasLeidas(principal.getName())));
    }
}
