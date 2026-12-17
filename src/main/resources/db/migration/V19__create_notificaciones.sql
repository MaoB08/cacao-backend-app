-- ============================================================================
-- V19: Notificaciones en la app
-- Bandeja por usuario generada por eventos reales (visitas técnicas y
-- diagnósticos con alerta). Sustituye los avisos estáticos del frontend.
-- ============================================================================

CREATE TABLE notificaciones (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    usuario_id    UUID NOT NULL REFERENCES usuarios(id) ON DELETE CASCADE,
    tipo          VARCHAR(40)  NOT NULL,
    titulo        VARCHAR(150) NOT NULL,
    mensaje       VARCHAR(500) NOT NULL,
    referencia_id UUID,
    leida         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at    TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_notificaciones_usuario_fecha ON notificaciones(usuario_id, created_at DESC);
CREATE INDEX idx_notificaciones_no_leidas     ON notificaciones(usuario_id) WHERE leida = FALSE;
