-- ============================================================================
-- V18: Asegurar ON DELETE SET NULL en referencias opcionales a lotes en visitas
-- Evita errores de integridad referencial al eliminar un lote o cascadas de finca.
-- ============================================================================

ALTER TABLE visitas_tecnicas
    DROP CONSTRAINT IF EXISTS visitas_tecnicas_lote_id_fkey;

ALTER TABLE visitas_tecnicas
    ADD CONSTRAINT fk_visitas_lote
    FOREIGN KEY (lote_id) REFERENCES lotes(id) ON DELETE SET NULL;

ALTER TABLE visita_imagenes
    DROP CONSTRAINT IF EXISTS visita_imagenes_lote_id_fkey;

ALTER TABLE visita_imagenes
    ADD CONSTRAINT fk_visita_imagenes_lote
    FOREIGN KEY (lote_id) REFERENCES lotes(id) ON DELETE SET NULL;
