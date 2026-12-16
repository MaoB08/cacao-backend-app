package com.cacaoscan.backend.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Asegura en cada arranque las tres fincas demo y su asignación al agrónomo.
 * Solo activo con el perfil dev (el perfil "local" lo incluye por grupo).
 * Nunca en el perfil por defecto: un despliegue sin perfil no debe tener datos demo.
 * No crea duplicados; si los usuarios demo no existen, no inserta registros.
 */
@Component
@Profile("dev")
public class FincasDemoStartupSeeder implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    public FincasDemoStartupSeeder(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        // Reactivar las cuentas demo que DemoAccountGuard pudo desactivar en un arranque sin perfil dev.
        jdbcTemplate.update("UPDATE usuarios SET activo = true, updated_at = now() "
                + "WHERE activo = false AND email IN (" + DemoAccounts.sqlInList() + ")");

        jdbcTemplate.update("""
                WITH fincas_demo(nombre, departamento, municipio, vereda, area_total_hectareas, descripcion) AS (
                    VALUES
                        ('Finca El Porvenir', 'Norte de Santander', 'Ocaña', 'Vereda El Llano', 6.2500::numeric,
                         'Finca de demostración para seguimiento agronómico.'),
                        ('Finca La Esperanza', 'Norte de Santander', 'Ocaña', 'Vereda Aguas Claras', 4.8000::numeric,
                         'Finca de demostración con cultivo de cacao.'),
                        ('Finca San Miguel', 'Norte de Santander', 'Ocaña', 'Vereda Las Mercedes', 7.1000::numeric,
                         'Finca de demostración para revisión técnica.')
                )
                INSERT INTO fincas (
                    id, usuario_id, nombre, departamento, municipio, vereda,
                    area_total_hectareas, descripcion, activa, created_at, updated_at
                )
                SELECT gen_random_uuid(), u.id, fd.nombre, fd.departamento, fd.municipio, fd.vereda,
                       fd.area_total_hectareas, fd.descripcion, true, now(), now()
                FROM usuarios u
                CROSS JOIN fincas_demo fd
                WHERE u.email = 'agricultor@cacao.com'
                  AND NOT EXISTS (
                      SELECT 1 FROM fincas f WHERE f.usuario_id = u.id AND f.nombre = fd.nombre
                  )
                """);

        jdbcTemplate.update("""
                UPDATE fincas f
                SET activa = true, updated_at = now()
                FROM usuarios u
                WHERE f.usuario_id = u.id
                  AND u.email = 'agricultor@cacao.com'
                  AND f.nombre IN ('Finca El Porvenir', 'Finca La Esperanza', 'Finca San Miguel')
                  AND f.activa = false
                """);

        jdbcTemplate.update("""
                INSERT INTO agronomo_fincas (id, agronomo_id, finca_id, activa, created_at)
                SELECT gen_random_uuid(), a.id, f.id, true, now()
                FROM usuarios a
                JOIN fincas f ON f.usuario_id = (
                    SELECT agricultor.id FROM usuarios agricultor
                    WHERE agricultor.email = 'agricultor@cacao.com'
                )
                WHERE a.email = 'experto@cacao.com'
                  AND f.nombre IN ('Finca El Porvenir', 'Finca La Esperanza', 'Finca San Miguel')
                ON CONFLICT (agronomo_id, finca_id) DO UPDATE SET activa = true
                """);
    }
}
