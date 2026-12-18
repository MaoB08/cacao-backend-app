package com.cacaoscan.backend.util;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;

class MomentoClienteTest {

    @Test
    void respetaLaHoraDelCampo() {
        Instant ayer = Instant.now().minus(Duration.ofDays(1));
        assertEquals(LocalDateTime.ofInstant(ayer, ZoneId.systemDefault()), MomentoCliente.oAhora(ayer));
    }

    @Test
    void ignoraRelojesMalPuestos() {
        LocalDateTime antes = LocalDateTime.now().minusSeconds(1);
        for (Instant malo : new Instant[]{null, Instant.EPOCH, Instant.now().plus(Duration.ofHours(3))}) {
            LocalDateTime r = MomentoCliente.oAhora(malo);
            assertTrue(r.isAfter(antes) && r.isBefore(LocalDateTime.now().plusSeconds(1)), "con " + malo);
        }
    }
}
