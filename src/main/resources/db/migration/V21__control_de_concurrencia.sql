-- ============================================================================
-- V21: Control de concurrencia
-- Versión de fila (bloqueo optimista de JPA): si dos personas o dispositivos
-- modifican el mismo registro a la vez, el segundo recibe un aviso en lugar de
-- pisar el cambio del primero. No modifica datos existentes.
-- ============================================================================

ALTER TABLE visitas_tecnicas ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE lotes ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE usuarios ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

-- Las sesiones se consultan por usuario al iniciar sesión
CREATE INDEX idx_refresh_tokens_usuario ON refresh_tokens(usuario_id, created_at DESC);
