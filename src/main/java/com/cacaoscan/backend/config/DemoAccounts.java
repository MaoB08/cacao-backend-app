package com.cacaoscan.backend.config;

import java.util.List;

/**
 * Cuentas de demostración creadas por las migraciones de db/seed-dev.
 * Tienen contraseña conocida: solo deben estar activas con el perfil dev.
 */
public final class DemoAccounts {

    public static final List<String> EMAILS = List.of(
            "agricultor@cacao.com",
            "experto@cacao.com",
            "pedro.cacao@cacao.com"
    );

    private DemoAccounts() {
    }

    /** Lista lista para usar dentro de una cláusula SQL IN (valores constantes, no entrada de usuario). */
    static String sqlInList() {
        return String.join(",", EMAILS.stream().map(e -> "'" + e + "'").toList());
    }
}
