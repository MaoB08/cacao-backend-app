-- ============================================================================
-- V20: Corregir la respuesta de conectividad del Centro de Ayuda
-- La respuesta original (V4) prometía sincronización automática de datos
-- capturados sin conexión, que la app no implementa. Se describe el
-- comportamiento real.
-- ============================================================================

UPDATE ayuda_preguntas
SET respuesta = 'Para analizar fotos, consultar el mapa de lotes, registrar ventas y hablar con expertos necesitas conexión a internet. '
             || 'Sin señal puedes seguir viendo la información que ya estaba cargada en pantalla. '
             || 'Si eres agrónomo, el borrador de una visita en curso se guarda en el teléfono y podrás finalizarla cuando recuperes la conexión. '
             || 'Lo que no se haya enviado no se sincroniza solo: vuelve a intentarlo cuando tengas cobertura.'
WHERE pregunta = '¿Funciona la aplicación sin internet?';
