-- ============================================================================
-- V22: Envíos del teléfono que se pueden repetir sin duplicar
-- La app guarda lo que se registra sin señal y lo envía después. Si la respuesta
-- del servidor se pierde, vuelve a enviar con la misma clave: aquí se reconoce y
-- se devuelve el registro ya creado. Las filas existentes quedan con clave nula.
-- ============================================================================

ALTER TABLE ventas_cacao ADD COLUMN clave_cliente UUID;
ALTER TABLE diagnosticos ADD COLUMN clave_cliente UUID;
ALTER TABLE lotes ADD COLUMN clave_cliente UUID;
ALTER TABLE visita_imagenes ADD COLUMN clave_cliente UUID;
ALTER TABLE visitas_tecnicas ADD COLUMN clave_finalizacion UUID;

CREATE UNIQUE INDEX uq_ventas_clave_cliente ON ventas_cacao(usuario_id, clave_cliente);
CREATE UNIQUE INDEX uq_diagnosticos_clave_cliente ON diagnosticos(usuario_id, clave_cliente);
CREATE UNIQUE INDEX uq_lotes_clave_cliente ON lotes(finca_id, clave_cliente);
CREATE UNIQUE INDEX uq_visita_imagenes_clave_cliente ON visita_imagenes(visita_id, clave_cliente);
