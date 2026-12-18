package com.cacaoscan.backend.service;

import com.cacaoscan.backend.dto.DiagnosticoDTOs.*;
import com.cacaoscan.backend.model.Diagnostico;
import com.cacaoscan.backend.model.Rol;
import com.cacaoscan.backend.model.Usuario;
import com.cacaoscan.backend.repository.AgronomoFincaRepository;
import com.cacaoscan.backend.repository.DiagnosticoRepository;
import com.cacaoscan.backend.repository.UsuarioRepository;
import com.cacaoscan.backend.service.VisitaImagenService.ArchivoImagenResponse;
import com.cacaoscan.backend.util.ImageValidationUtils;
import com.cacaoscan.backend.util.Miniaturas;
import com.cacaoscan.backend.util.Paginacion;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class DiagnosticoService {

    private static final Set<String> TIPOS_PERMITIDOS = Set.of(
            "image/jpeg", "image/png", "image/webp", "image/jpg"
    );
    private static final Pattern SAFE_FILENAME_PATTERN =
            Pattern.compile("^[a-zA-Z0-9_\\-]+\\.(jpg|jpeg|png|webp)$");

    @org.springframework.beans.factory.annotation.Value("${app.uploads.dir:uploads}")
    private String uploadsDir;

    @org.springframework.beans.factory.annotation.Value("${app.base-url:http://localhost:8080}")
    private String baseUrl;

    private final DiagnosticoRepository diagnosticoRepository;
    private final UsuarioRepository usuarioRepository;
    private final ObjectMapper objectMapper;
    private final MlServiceClient mlServiceClient;
    private AgronomoFincaRepository agronomoFincaRepository;
    private NotificacionService notificacionService;

    public DiagnosticoService(DiagnosticoRepository diagnosticoRepository,
                              UsuarioRepository usuarioRepository,
                              ObjectMapper objectMapper,
                              MlServiceClient mlServiceClient) {
        this.diagnosticoRepository = diagnosticoRepository;
        this.usuarioRepository = usuarioRepository;
        this.objectMapper = objectMapper;
        this.mlServiceClient = mlServiceClient;
    }

    @Autowired
    public DiagnosticoService(DiagnosticoRepository diagnosticoRepository,
                              UsuarioRepository usuarioRepository,
                              ObjectMapper objectMapper,
                              MlServiceClient mlServiceClient,
                              AgronomoFincaRepository agronomoFincaRepository,
                              NotificacionService notificacionService) {
        this(diagnosticoRepository, usuarioRepository, objectMapper, mlServiceClient);
        this.agronomoFincaRepository = agronomoFincaRepository;
        this.notificacionService = notificacionService;
    }

    /**
     * Procesa la imagen real enviándola al servicio de inferencia neuronal (MobileNetV3-Large).
     * No genera resultados inventados: si el modelo falla o no responde, se lanza excepción explícita.
     */
    public DiagnosticoResponse procesarAnalisisIA(MultipartFile imagen, String userEmail) {
        // 1. Validar archivo (tamaño, tipo MIME, firma binaria y decodificación real)
        if (imagen == null || imagen.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La imagen está vacía o no fue proporcionada.");
        }
        if (imagen.getSize() > ImageValidationUtils.MAX_IMAGE_SIZE_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La imagen excede el tamaño máximo permitido de 5MB.");
        }

        String contentType = imagen.getContentType();
        if (contentType == null || !TIPOS_PERMITIDOS.contains(contentType.toLowerCase())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Formato de imagen no soportado. Formatos válidos: JPEG, PNG o WebP.");
        }

        byte[] bytes;
        try {
            bytes = imagen.getBytes();
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se pudo leer el archivo de imagen.");
        }

        String detectedMime = ImageValidationUtils.detectImageType(bytes);
        if (detectedMime == null || !ImageValidationUtils.ALLOWED_IMAGE_MIME_TYPES.contains(detectedMime)
                || !ImageValidationUtils.isDecodableImage(bytes, detectedMime)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Imagen inválida o corrupta. Solo se admiten archivos reales JPEG, PNG o WebP.");
        }

        // 2. Enviar al microservicio ML
        String requestId = UUID.randomUUID().toString();
        MlPredictionResponse mlResponse = mlServiceClient.predict(imagen, requestId);

        if (mlResponse.getTopPrediction() == null) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "El clasificador no devolvió predicciones válidas.");
        }

        String topClass = mlResponse.getTopPrediction().getClassCode();
        double prob = mlResponse.getTopPrediction().getProbability();

        // 3. Mapear al DTO de CultivIA
        DiagnosticoResponse response = new DiagnosticoResponse();
        response.setId(UUID.randomUUID());
        response.setCodigoClase(topClass);
        response.setProbabilidad(prob);
        response.setConfianza(String.format(java.util.Locale.US, "%.1f%%", prob * 100));
        response.setModelVersion(mlResponse.getModelVersion());
        response.setConcluyente("ok".equalsIgnoreCase(mlResponse.getStatus()));

        // Guardar archivo físico en uploads/diagnosticos bajo acceso autenticado
        String ownerPrefix = usuarioRepository.findByIdentificador(userEmail)
                .map(u -> u.getId().toString() + "_")
                .orElse("");
        String fotoUrl = "";
        try {
            Path uploadPath = Paths.get(uploadsDir != null ? uploadsDir : "uploads", "diagnosticos");
            Files.createDirectories(uploadPath);

            String ext = ImageValidationUtils.getSafeExtension(detectedMime);
            String fileName = ownerPrefix + requestId + ext;
            Path filePath = uploadPath.resolve(fileName);
            Files.write(filePath, bytes);

            String safeBase = baseUrl != null ? baseUrl : "http://localhost:8080";
            fotoUrl = safeBase + "/api/v1/diagnosticos/archivo/" + fileName;
        } catch (Exception e) {
            fotoUrl = "";
        }
        response.setImagenUrl(fotoUrl);

        // 4. Mapear clase a enfermedad agronómica
        mapearClaseAEnfermedad(response, topClass);

        // 5. Asignar recomendaciones agronómicas aprobadas (contenido estático)
        response.setRecomendaciones(obtenerRecomendacionesPorClase(topClass));

        return response;
    }

    /**
     * Mapea el código de clase del modelo a los campos agronómicos.
     * Escoba de bruja y otras enfermedades fuera del alcance del modelo quedan excluidas.
     */
    private void mapearClaseAEnfermedad(DiagnosticoResponse response, String classCode) {
        if (classCode == null) classCode = "";

        switch (classCode) {
            case "healthy" -> {
                response.setTieneEnfermedad(false);
                response.setNombreEnfermedad("Mazorca Sana");
                response.setNombreCientifico("Theobroma cacao L.");
                response.setSeveridad("Nula");
            }
            case "monilia_m1" -> {
                response.setTieneEnfermedad(true);
                response.setNombreEnfermedad("Moniliasis — Etapa inicial");
                response.setNombreCientifico("Moniliophthora roreri");
                response.setSeveridad("Baja — abultamientos o deformaciones visibles");
            }
            case "monilia_m2" -> {
                response.setTieneEnfermedad(true);
                response.setNombreEnfermedad("Moniliasis — Etapa intermedia");
                response.setNombreCientifico("Moniliophthora roreri");
                response.setSeveridad("Media — mancha café/aceitosa");
            }
            case "monilia_m3" -> {
                response.setTieneEnfermedad(true);
                response.setNombreEnfermedad("Moniliasis — Etapa avanzada");
                response.setNombreCientifico("Moniliophthora roreri");
                response.setSeveridad("Alta — esporulación blanca visible");
            }
            default -> {
                response.setTieneEnfermedad(false);
                response.setNombreEnfermedad("Resultado no determinado");
                response.setNombreCientifico("Theobroma cacao L.");
                response.setSeveridad("No concluyente");
            }
        }
    }

    /**
     * Devuelve recomendaciones agronómicas revisadas según la clase detectada.
     * Contenido agronómico estático validado por expertos.
     */
    private List<RecomendacionItem> obtenerRecomendacionesPorClase(String classCode) {
        List<RecomendacionItem> recs = new ArrayList<>();
        if (classCode == null) classCode = "";

        switch (classCode) {
            case "healthy" -> {
                recs.add(new RecomendacionItem("1", "verde",
                        "Mantener monitoreo periódico",
                        "Inspeccione los frutos semanalmente durante la fase de llenado."));
                recs.add(new RecomendacionItem("2", "verde",
                        "Buenas prácticas de poda",
                        "Mantenga la aireación del dosel para prevenir acumulación de humedad excesiva."));
            }
            case "monilia_m1" -> {
                recs.add(new RecomendacionItem("1", "naranja",
                        "Monitoreo intensivo",
                        "Revise los frutos cercanos; las gibas o abultamientos pueden indicar infección temprana."));
                recs.add(new RecomendacionItem("2", "naranja",
                        "Considerar remoción preventiva",
                        "Si se confirma la infección temprana, retire el fruto antes de que aparezcan manchas."));
                recs.add(new RecomendacionItem("3", "cafe",
                        "Consultar agrónomo",
                        "Solicite evaluación técnica para confirmar y planificar medidas preventivas en el lote."));
            }
            case "monilia_m2" -> {
                recs.add(new RecomendacionItem("1", "rojo",
                        "Retirar fruto afectado",
                        "Corte el fruto con tijeras de podar desinfectadas para evitar transmitir esporas."));
                recs.add(new RecomendacionItem("2", "naranja",
                        "Enterrar bajo hojarasca",
                        "Entierre el fruto afectado bajo una capa gruesa de hojarasca para reducir la carga de inóculo."));
                recs.add(new RecomendacionItem("3", "cafe",
                        "Consultar agrónomo",
                        "Reciba asesoría técnica especializada para el manejo integrado de la moniliasis en su parcela."));
            }
            case "monilia_m3" -> {
                recs.add(new RecomendacionItem("1", "rojo",
                        "Retirar fruto inmediatamente",
                        "La masa blanca de esporas es altamente contagiosa con el viento. Retire y entierre de inmediato."));
                recs.add(new RecomendacionItem("2", "rojo",
                        "Inspeccionar frutos circundantes",
                        "Los frutos del mismo árbol y árboles vecinos tienen alto riesgo de infección por dispersión."));
                recs.add(new RecomendacionItem("3", "cafe",
                        "Consultar agrónomo urgente",
                        "Se requiere plan de choque: podas de ventilación, mejora de drenaje y posible biofungicida."));
            }
            default -> {
                recs.add(new RecomendacionItem("1", "cafe",
                        "Resultado no concluyente",
                        "Tome una nueva fotografía con buena luz natural, enfocando directamente la zona sospechosa."));
                recs.add(new RecomendacionItem("2", "cafe",
                        "Consultar a un experto",
                        "Comuníquese con el servicio de agrónomos en la aplicación para una revisión visual directa."));
            }
        }
        return recs;
    }

    /**
     * Guarda el diagnóstico en la base de datos de la finca con trazabilidad del modelo.
     */
    @Transactional
    public DiagnosticoResponse guardarDiagnostico(DiagnosticoResponse dto, String userEmail) {
        Usuario usuario = usuarioRepository.findByIdentificador(userEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));

        if (dto.getClaveCliente() != null) {
            var repetido = diagnosticoRepository.findByUsuarioIdAndClaveCliente(usuario.getId(), dto.getClaveCliente());
            if (repetido.isPresent()) return mapToResponse(repetido.get());
        }

        Diagnostico entity = new Diagnostico();
        entity.setClaveCliente(dto.getClaveCliente());
        entity.setUsuario(usuario);
        entity.setImagenUrl(dto.getImagenUrl() != null ? dto.getImagenUrl() : "");
        entity.setTieneEnfermedad(dto.isTieneEnfermedad());
        entity.setNombreEnfermedad(dto.getNombreEnfermedad());
        entity.setNombreCientifico(dto.getNombreCientifico());
        entity.setCodigoClase(dto.getCodigoClase());
        entity.setProbabilidad(dto.getProbabilidad());
        entity.setConfianza(dto.getConfianza());
        entity.setSeveridad(dto.getSeveridad());
        entity.setModelVersion(dto.getModelVersion());
        entity.setConcluyente(dto.isConcluyente());

        try {
            entity.setRecomendacionesJson(objectMapper.writeValueAsString(dto.getRecomendaciones()));
        } catch (JsonProcessingException e) {
            entity.setRecomendacionesJson("[]");
        }

        Diagnostico saved = diagnosticoRepository.save(entity);
        notificarAgronomosSiEsAlerta(usuario, saved);
        return mapToResponse(saved);
    }

    /**
     * Avisa a los agrónomos asignados cuando el diagnóstico es una alerta activa,
     * con el mismo criterio que {@code countAlertasActivasByUsuarioId}.
     */
    private void notificarAgronomosSiEsAlerta(Usuario agricultor, Diagnostico d) {
        if (notificacionService == null || agronomoFincaRepository == null || !esAlerta(d)) {
            return;
        }
        for (Usuario agronomo : agronomoFincaRepository.findAgronomosAsignadosAAgricultor(agricultor)) {
            notificacionService.notificarDiagnosticoAlerta(agronomo, d);
        }
    }

    static boolean esAlerta(Diagnostico d) {
        if (!d.isTieneEnfermedad()) return false;
        String clase = d.getCodigoClase();
        String sev = d.getSeveridad();
        return "monilia_m2".equals(clase) || "monilia_m3".equals(clase)
                || (sev != null && sev.toUpperCase(java.util.Locale.ROOT).contains("ALTA"));
    }

    /**
     * Obtiene los diagnósticos del agricultor autenticado.
     */
    @Transactional(readOnly = true)
    public Page<DiagnosticoResponse> obtenerHistorialUsuario(String userEmail, int page, int size) {
        Usuario usuario = usuarioRepository.findByIdentificador(userEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));

        // El id desempata para que las páginas no repitan ni salten filas
        return diagnosticoRepository.findByUsuario(usuario,
                        Paginacion.de(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id")))
                .map(this::mapToResponse);
    }

    /**
     * Obtiene un diagnóstico si el solicitante es su dueño, un agrónomo asignado o un administrador.
     */
    @Transactional(readOnly = true)
    public DiagnosticoResponse obtenerDiagnostico(UUID diagnosticoId, String userEmail) {
        return mapToResponse(buscarConAcceso(diagnosticoId, userEmail));
    }

    private DiagnosticoResponse mapToResponse(Diagnostico entity) {
        DiagnosticoResponse dto = new DiagnosticoResponse();
        dto.setId(entity.getId());
        dto.setImagenUrl(entity.getImagenUrl());
        dto.setTieneEnfermedad(entity.isTieneEnfermedad());
        dto.setNombreEnfermedad(entity.getNombreEnfermedad());
        dto.setNombreCientifico(entity.getNombreCientifico());
        dto.setCodigoClase(entity.getCodigoClase());
        dto.setProbabilidad(entity.getProbabilidad() != null ? entity.getProbabilidad() : 0.0);
        dto.setConfianza(entity.getConfianza());
        dto.setSeveridad(entity.getSeveridad());
        dto.setModelVersion(entity.getModelVersion());
        dto.setConcluyente(entity.isConcluyente() != null ? entity.isConcluyente() : true);
        dto.setCreatedAt(entity.getCreatedAt());

        if (entity.getRecomendacionesJson() != null) {
            try {
                List<RecomendacionItem> items = objectMapper.readValue(
                        entity.getRecomendacionesJson(),
                        new TypeReference<List<RecomendacionItem>>() {}
                );
                dto.setRecomendaciones(items);
            } catch (Exception e) {
                dto.setRecomendaciones(new ArrayList<>());
            }
        }
        return dto;
    }

    @Transactional(readOnly = true)
    public ArchivoImagenResponse obtenerArchivoImagen(String fileName, String userEmail, boolean miniatura) {
        if (fileName == null || !SAFE_FILENAME_PATTERN.matcher(fileName).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nombre de archivo inválido");
        }

        Usuario solicitante = usuarioRepository.findByIdentificador(userEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Usuario no encontrado"));

        boolean autorizado = fileName.startsWith(solicitante.getId() + "_");
        if (!autorizado) {
            Diagnostico diag = diagnosticoRepository.findFirstByImagenUrlEndingWith("/" + fileName)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "No tienes acceso a esta imagen"));
            autorizado = tieneAccesoADiagnostico(solicitante, diag);
        }
        if (!autorizado) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tienes acceso a esta imagen");
        }

        return leerArchivoDiagnostico(fileName, miniatura);
    }

    @Transactional(readOnly = true)
    public ArchivoImagenResponse obtenerImagenPorDiagnostico(UUID diagnosticoId, String userEmail) {
        Diagnostico diag = buscarConAcceso(diagnosticoId, userEmail);

        String url = diag.getImagenUrl();
        if (url == null || url.isBlank()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "El diagnóstico no tiene imagen asociada");
        }
        int lastSlash = url.lastIndexOf('/');
        String fileName = lastSlash >= 0 ? url.substring(lastSlash + 1) : url;
        if (!SAFE_FILENAME_PATTERN.matcher(fileName).matches()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Imagen no disponible en almacenamiento local");
        }
        return leerArchivoDiagnostico(fileName, false);
    }

    private Diagnostico buscarConAcceso(UUID diagnosticoId, String userEmail) {
        Usuario solicitante = usuarioRepository.findByIdentificador(userEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Usuario no encontrado"));

        Diagnostico diag = diagnosticoRepository.findById(diagnosticoId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Diagnóstico no encontrado"));

        if (!tieneAccesoADiagnostico(solicitante, diag)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tienes acceso a este diagnóstico");
        }
        return diag;
    }

    private boolean tieneAccesoADiagnostico(Usuario solicitante, Diagnostico diag) {
        if (diag.getUsuario() == null) {
            return false;
        }
        if (diag.getUsuario().getId().equals(solicitante.getId()) || solicitante.getRol() == Rol.ADMIN) {
            return true;
        }
        if (solicitante.getRol() == Rol.EXPERTO && agronomoFincaRepository != null) {
            return agronomoFincaRepository.existsAsignacionConAgricultor(solicitante, diag.getUsuario());
        }
        return false;
    }

    private ArchivoImagenResponse leerArchivoDiagnostico(String fileName, boolean miniatura) {
        Path baseDir = Paths.get(uploadsDir != null ? uploadsDir : "uploads", "diagnosticos").toAbsolutePath().normalize();
        Path target = baseDir.resolve(fileName).normalize();
        if (!target.startsWith(baseDir) || !Files.exists(target)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Archivo de imagen no encontrado");
        }
        try {
            byte[] data = miniatura
                    ? Miniaturas.leer(target, baseDir.resolveSibling("miniaturas"))
                    : Files.readAllBytes(target);
            String mime = ImageValidationUtils.detectImageType(data);
            if (mime == null) {
                mime = "image/jpeg";
            }
            return new ArchivoImagenResponse(new ByteArrayResource(data), mime, data.length);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Error al leer la imagen");
        }
    }
}
