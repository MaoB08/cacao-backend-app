package com.cacaoscan.backend.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record NotificacionResponse(
        UUID id,
        String tipo,
        String titulo,
        String mensaje,
        UUID referenciaId,
        boolean leida,
        LocalDateTime createdAt
) {}
