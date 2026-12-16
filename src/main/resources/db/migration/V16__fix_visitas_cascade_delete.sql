-- ============================================================================
-- V16: Política de borrado en cascada para visitas técnicas
-- Permite eliminar usuario o finca sin violar restricciones de clave foránea.
-- ============================================================================

ALTER TABLE visitas_tecnicas
    DROP CONSTRAINT IF EXISTS visitas_tecnicas_finca_id_fkey;

ALTER TABLE visitas_tecnicas
    ADD CONSTRAINT fk_visitas_finca
    FOREIGN KEY (finca_id) REFERENCES fincas(id) ON DELETE CASCADE;

ALTER TABLE visitas_tecnicas
    DROP CONSTRAINT IF EXISTS visitas_tecnicas_agricultor_id_fkey;

ALTER TABLE visitas_tecnicas
    ADD CONSTRAINT fk_visitas_agricultor
    FOREIGN KEY (agricultor_id) REFERENCES usuarios(id) ON DELETE CASCADE;

ALTER TABLE visitas_tecnicas
    DROP CONSTRAINT IF EXISTS visitas_tecnicas_agronomo_id_fkey;

ALTER TABLE visitas_tecnicas
    ADD CONSTRAINT fk_visitas_agronomo
    FOREIGN KEY (agronomo_id) REFERENCES usuarios(id) ON DELETE CASCADE;
