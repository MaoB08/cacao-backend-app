package com.cacaoscan.backend.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Fuera del perfil dev, desactiva las cuentas demo si existen en la base
 * (por ejemplo, una base creada antes en desarrollo). No borra datos ni cambia
 * contraseñas: al volver a arrancar con el perfil dev, FincasDemoStartupSeeder
 * las reactiva.
 */
@Component
@Profile("!dev")
public class DemoAccountGuard implements ApplicationRunner {

    private static final Logger logger = LoggerFactory.getLogger(DemoAccountGuard.class);

    private final JdbcTemplate jdbcTemplate;

    public DemoAccountGuard(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        int desactivadas = jdbcTemplate.update(
                "UPDATE usuarios SET activo = false, updated_at = now() "
                        + "WHERE activo = true AND email IN (" + DemoAccounts.sqlInList() + ")");
        if (desactivadas > 0) {
            logger.warn("Se desactivaron {} cuenta(s) demo con contraseña conocida porque el perfil dev no está activo.",
                    desactivadas);
        }
    }
}
