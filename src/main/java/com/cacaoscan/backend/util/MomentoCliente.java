package com.cacaoscan.backend.util;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Hora en que algo ocurrió en el campo, enviada por el teléfono cuando recupera señal.
 * El reloj del teléfono puede estar mal: una hora futura o demasiado antigua se ignora
 * y se usa la del servidor.
 */
public final class MomentoCliente {

    private static final Duration ANTIGUEDAD_MAXIMA = Duration.ofDays(60);

    private MomentoCliente() {
    }

    public static LocalDateTime oAhora(Instant momento) {
        Instant ahora = Instant.now();
        boolean creible = momento != null && !momento.isAfter(ahora)
                && momento.isAfter(ahora.minus(ANTIGUEDAD_MAXIMA));
        return LocalDateTime.ofInstant(creible ? momento : ahora, ZoneId.systemDefault());
    }
}
