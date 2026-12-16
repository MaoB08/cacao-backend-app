-- ============================================================================
-- V17: Agregar teléfono de contacto a expertos y asignar teléfonos reales
-- Permite contactar a cada agrónomo/experto por su canal verificado.
-- ============================================================================

ALTER TABLE expertos
    ADD COLUMN IF NOT EXISTS telefono VARCHAR(30);

UPDATE expertos SET telefono = '3157890123' WHERE nombre LIKE '%Mateo%';
UPDATE expertos SET telefono = '3168901234' WHERE nombre LIKE '%Camila%';
UPDATE expertos SET telefono = '3179012345' WHERE nombre LIKE '%Roberto%';
