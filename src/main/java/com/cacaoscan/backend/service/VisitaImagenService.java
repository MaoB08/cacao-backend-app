package com.cacaoscan.backend.service;

import com.cacaoscan.backend.dto.DiagnosticoDTOs.DiagnosticoResponse;
import com.cacaoscan.backend.dto.VisitaDTOs.*;
import com.cacaoscan.backend.exception.ResourceNotFoundException;
import com.cacaoscan.backend.model.*;
import com.cacaoscan.backend.repository.*;
import com.cacaoscan.backend.util.ImageValidationUtils;
import com.cacaoscan.backend.util.Miniaturas;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Servicio para gestión y almacenamiento privado de imágenes de visitas técnicas,
 * así como la integración con el servicio neuronal de análisis IA.
 */
@Service
public class VisitaImagenService {

    private static final Logger log = LoggerFactory.getLogger(VisitaImagenService.class);
    private static final long MAX_FILE_SIZE = ImageValidationUtils.MAX_IMAGE_SIZE_BYTES;
    private static final List<String> ALLOWED_TYPES = List.of("image/jpeg", "image/png", "image/webp");

    private final VisitaTecnicaRepository visitaRepository;
    private final VisitaImagenRepository visitaImagenRepository;
    private final LoteRepository loteRepository;
    private final AgronomoFincaService agronomoFincaService;
    private final DiagnosticoRepository diagnosticoRepository;
    private final UsuarioRepository usuarioRepository;
    private final DiagnosticoService diagnosticoService;
    private final TransactionTemplate transaccion;

    @Value("${app.uploads.dir:uploads}")
    private String uploadsDir;

    @Value("${app.base-url:http://localhost:8080}")
    private String baseUrl;

    @Value("${app.ml-service.url:http://localhost:8000}")
    private String mlServiceUrl;

    @Autowired
    public VisitaImagenService(VisitaTecnicaRepository visitaRepository,
                               VisitaImagenRepository visitaImagenRepository,
                               LoteRepository loteRepository,
                               AgronomoFincaService agronomoFincaService,
                               DiagnosticoRepository diagnosticoRepository,
                               UsuarioRepository usuarioRepository,
                               DiagnosticoService diagnosticoService,
                               PlatformTransactionManager transactionManager) {
        this.visitaRepository = visitaRepository;
        this.visitaImagenRepository = visitaImagenRepository;
        this.loteRepository = loteRepository;
        this.agronomoFincaService = agronomoFincaService;
        this.diagnosticoRepository = diagnosticoRepository;
        this.usuarioRepository = usuarioRepository;
        this.diagnosticoService = diagnosticoService;
        this.transaccion = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    public VisitaImagenService(VisitaTecnicaRepository visitaRepository,
                               VisitaImagenRepository visitaImagenRepository,
                               LoteRepository loteRepository,
                               AgronomoFincaService agronomoFincaService,
                               DiagnosticoRepository diagnosticoRepository,
                               UsuarioRepository usuarioRepository) {
        this(visitaRepository, visitaImagenRepository, loteRepository,
             agronomoFincaService, diagnosticoRepository, usuarioRepository, null, null);
    }

    // ======================== Subir Imagen ========================

    @Transactional
    public VisitaImagenResponse subirImagen(UUID visitaId, MultipartFile file, UUID loteId,
                                            String notas, String userEmail) {
        return subirImagen(visitaId, file, loteId, notas, null, userEmail);
    }

    @Transactional
    public VisitaImagenResponse subirImagen(UUID visitaId, MultipartFile file, UUID loteId,
                                            String notas, UUID claveCliente, String userEmail) {
        Usuario agronomo = agronomoFincaService.obtenerAgronomo(userEmail);
        VisitaTecnica visita = obtenerVisitaVerificada(visitaId, agronomo);

        // Envío repetido: se comprueba antes del estado porque la visita puede haber terminado ya
        if (claveCliente != null) {
            var repetida = visitaImagenRepository.findByVisitaAndClaveCliente(visita, claveCliente);
            if (repetida.isPresent()) return toImagenResponse(repetida.get());
        }

        // Validar estado de la visita (debe estar EN_CURSO para registrar evidencia de campo)
        if (visita.getEstado() != EstadoVisita.EN_CURSO) {
            throw new IllegalArgumentException(
                    "Solo se pueden subir imágenes a visitas en estado EN_CURSO. Estado actual: " + visita.getEstado());
        }

        // Validar archivo no vacío y tamaño
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("El archivo de imagen no puede estar vacío");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("El archivo excede el tamaño máximo permitido de 5MB");
        }

        // Validar formato por firma de bytes (Magic Bytes) y decodificación real
        byte[] fileBytes;
        try {
            fileBytes = file.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("No se pudo leer el contenido del archivo");
        }

        String detectedMime = ImageValidationUtils.detectImageType(fileBytes);
        if (detectedMime == null || !ALLOWED_TYPES.contains(detectedMime)
                || !ImageValidationUtils.isDecodableImage(fileBytes, detectedMime)) {
            throw new IllegalArgumentException(
                    "Formato de imagen inválido o corrupto. Solo se admiten archivos JPEG, PNG o WEBP reales.");
        }

        // Validar lote opcional
        Lote lote = null;
        if (loteId != null) {
            lote = loteRepository.findById(loteId)
                    .orElseThrow(() -> new ResourceNotFoundException("Lote no encontrado"));
            if (!lote.getFinca().getId().equals(visita.getFinca().getId())) {
                throw new IllegalArgumentException("El lote no pertenece a la finca de la visita");
            }
        }

        // Guardar archivo en directorio privado
        UUID imagenId = UUID.randomUUID();
        String extension = ImageValidationUtils.getSafeExtension(detectedMime);
        String fileName = imagenId + extension;

        try {
            Path privatePath = Paths.get(uploadsDir, "visitas", visitaId.toString());
            Files.createDirectories(privatePath);
            Path filePath = privatePath.resolve(fileName);
            Files.write(filePath, fileBytes);
        } catch (IOException e) {
            log.error("Error al almacenar imagen privada de visita {}: {}", visitaId, e.getMessage());
            throw new RuntimeException("Error al almacenar la imagen en el servidor", e);
        }

        // Crear registro apuntando al endpoint autenticado de descarga segura
        String imagenUrl = baseUrl + "/api/v1/visitas/" + visitaId + "/imagenes/" + imagenId + "/archivo";

        VisitaImagen imagen = new VisitaImagen();
        imagen.setId(imagenId);
        imagen.setClaveCliente(claveCliente);
        imagen.setVisita(visita);
        imagen.setLote(lote);
        imagen.setNotas(notas);
        imagen.setImagenUrl(imagenUrl);

        VisitaImagen saved = visitaImagenRepository.save(imagen);
        return toImagenResponse(saved);
    }

    // ======================== Listar Galería ========================

    @Transactional(readOnly = true)
    public List<VisitaImagenResponse> listarImagenes(UUID visitaId, String userEmail) {
        Usuario usuario = obtenerUsuario(userEmail);
        VisitaTecnica visita = visitaRepository.findById(visitaId)
                .orElseThrow(() -> new ResourceNotFoundException("Visita no encontrada"));

        validarAccesoVisita(visita, usuario);

        return visitaImagenRepository.findByVisitaOrderByCreatedAtDesc(visita)
                .stream()
                .map(this::toImagenResponse)
                .collect(Collectors.toList());
    }

    // ======================== Descargar / Servir Archivo ========================

    @Transactional(readOnly = true)
    public ArchivoImagenResponse obtenerArchivo(UUID visitaId, UUID imagenId, String userEmail, boolean miniatura) {
        Usuario usuario = obtenerUsuario(userEmail);
        VisitaTecnica visita = visitaRepository.findById(visitaId)
                .orElseThrow(() -> new ResourceNotFoundException("Visita no encontrada"));

        validarAccesoVisita(visita, usuario);

        VisitaImagen imagen = visitaImagenRepository.findById(imagenId)
                .orElseThrow(() -> new ResourceNotFoundException("Imagen no encontrada"));

        if (!imagen.getVisita().getId().equals(visita.getId())) {
            throw new IllegalArgumentException("La imagen no pertenece a la visita indicada");
        }

        // Buscar archivo en directorio privado
        Path targetFile = localizarArchivoFisico(visitaId, imagen);
        try {
            byte[] data = miniatura
                    ? Miniaturas.leer(targetFile, Paths.get(uploadsDir, "miniaturas"))
                    : Files.readAllBytes(targetFile);
            String mime = ImageValidationUtils.detectImageType(data);
            if (mime == null) mime = "image/jpeg";

            return new ArchivoImagenResponse(new ByteArrayResource(data), mime, data.length);
        } catch (IOException e) {
            log.error("Error al leer archivo de imagen {}: {}", imagenId, e.getMessage());
            throw new RuntimeException("Error al leer el archivo de imagen", e);
        }
    }

    // ======================== Análisis IA (MA-17) ========================

    /**
     * Sin @Transactional a propósito: la IA puede tardar y no debe retener una conexión de base
     * de datos mientras tanto. Solo el guardado final va en una transacción.
     */
    public AnalisisImagenResponse analizarImagen(UUID visitaId, UUID imagenId, String userEmail) {
        Usuario agronomo = agronomoFincaService.obtenerAgronomo(userEmail);
        VisitaTecnica visita = obtenerVisitaVerificada(visitaId, agronomo);

        VisitaImagen imagen = visitaImagenRepository.findById(imagenId)
                .orElseThrow(() -> new ResourceNotFoundException("Imagen no encontrada"));

        if (!imagen.getVisita().getId().equals(visita.getId())) {
            throw new IllegalArgumentException("La imagen no pertenece a la visita indicada");
        }

        // Verificar si el servicio de red neuronal está configurado y disponible
        if (diagnosticoService == null || mlServiceUrl == null || mlServiceUrl.isBlank()) {
            log.info("Servicio de análisis neuronal no configurado o DiagnosticoService no disponible. Respondiendo estado no_disponible de forma veraz.");
            AnalisisImagenResponse noDisp = new AnalisisImagenResponse();
            noDisp.setStatus("no_disponible");
            noDisp.setMensaje("Servicio de análisis IA no disponible en este momento");
            noDisp.setImagenId(imagenId);
            return noDisp;
        }

        try {
            // 1. Localizar archivo físico de la imagen de forma robusta (por URL o por ID)
            Path targetFile = localizarArchivoFisico(visitaId, imagen);

            byte[] bytes = Files.readAllBytes(targetFile);
            String contentType = ImageValidationUtils.detectImageType(bytes);
            if (contentType == null) contentType = "image/jpeg";
            String filename = targetFile.getFileName().toString();

            MultipartFile multipartFile = new ByteArrayMultipartFile(bytes, filename, contentType);

            // 2. Ejecutar análisis mediante red neuronal MobileNetV3
            DiagnosticoResponse diagResponse = diagnosticoService.procesarAnalisisIA(multipartFile, userEmail);

            // 3. Persistir diagnóstico con trazabilidad agronómica
            //    y vincularlo a la imagen: se guardan ambos o ninguno
            DiagnosticoResponse savedDiag = transaccion.execute(estado -> {
                DiagnosticoResponse guardado = diagnosticoService.guardarDiagnostico(diagResponse, userEmail);
                VisitaImagen actual = visitaImagenRepository.findById(imagenId)
                        .orElseThrow(() -> new ResourceNotFoundException("Imagen no encontrada"));
                actual.setAnalisis(diagnosticoRepository.findById(guardado.getId()).orElse(null));
                visitaImagenRepository.save(actual);
                return guardado;
            });

            // 4. Retornar respuesta exitosa
            AnalisisImagenResponse resp = new AnalisisImagenResponse();
            resp.setStatus("ok");
            resp.setMensaje("Diagnóstico IA generado exitosamente");
            resp.setImagenId(imagenId);
            resp.setAnalisisId(savedDiag.getId());
            resp.setEnfermedadDetectada(savedDiag.getNombreEnfermedad());
            resp.setNombreCientifico(savedDiag.getNombreCientifico());
            resp.setConfianza(savedDiag.getConfianza());
            resp.setSeveridad(savedDiag.getSeveridad());
            resp.setModelVersion(savedDiag.getModelVersion());
            resp.setFechaAnalisis(LocalDateTime.now());
            return resp;
        } catch (Exception e) {
            log.warn("Fallo al procesar análisis con servicio neuronal para imagen {}: {}", imagenId, e.getMessage());
            AnalisisImagenResponse errResp = new AnalisisImagenResponse();
            errResp.setStatus("no_disponible");
            errResp.setMensaje("No fue posible comunicarse con el servicio de análisis neuronal");
            errResp.setImagenId(imagenId);
            return errResp;
        }
    }

    private Path localizarArchivoFisico(UUID visitaId, VisitaImagen imagen) {
        Path visitDir = Paths.get(uploadsDir, "visitas", visitaId.toString());

        // 1. Intentar por el nombre de archivo extraído de imagenUrl (ej. a358835c-c686-4af5-8dac-f70a127a19cc.jpg)
        if (imagen.getImagenUrl() != null && !imagen.getImagenUrl().isBlank()) {
            String url = imagen.getImagenUrl();
            int lastSlash = url.lastIndexOf('/');
            String fileName = lastSlash >= 0 ? url.substring(lastSlash + 1) : url;
            Path candidate = visitDir.resolve(fileName).normalize();
            if (Files.exists(candidate)) {
                return candidate;
            }

            // Formato .../imagenes/{archivo}/archivo: el nombre del archivo es el penúltimo tramo
            String[] tramos = url.split("/");
            if ("archivo".equals(fileName) && tramos.length >= 2) {
                for (String ext : List.of(".jpg", ".png", ".webp")) {
                    Path porUrl = visitDir.resolve(tramos[tramos.length - 2] + ext).normalize();
                    if (porUrl.startsWith(visitDir.normalize()) && Files.exists(porUrl)) {
                        return porUrl;
                    }
                }
            }
        }

        // 2. Intentar buscar por el ID de la imagen en visitDir
        if (Files.exists(visitDir)) {
            UUID imagenId = imagen.getId();
            if (imagenId != null) {
                Path directCandidate = visitDir.resolve(imagenId.toString()).normalize();
                if (Files.exists(directCandidate)) return directCandidate;

                for (String ext : List.of(".jpg", ".png", ".webp", ".jpeg")) {
                    Path withExt = visitDir.resolve(imagenId + ext);
                    if (Files.exists(withExt)) return withExt;
                }

                try (var stream = Files.list(visitDir)) {
                    Optional<Path> found = stream
                            .filter(p -> p.getFileName().toString().startsWith(imagenId.toString()))
                            .findFirst();
                    if (found.isPresent()) return found.get();
                } catch (IOException ignored) {}
            }
        }

        throw new ResourceNotFoundException("Archivo físico de imagen no encontrado");
    }

    // ======================== Helpers y DTO interno ========================

    private Usuario obtenerUsuario(String email) {
        return usuarioRepository.findByIdentificador(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Usuario no encontrado"));
    }

    private VisitaTecnica obtenerVisitaVerificada(UUID visitaId, Usuario agronomo) {
        VisitaTecnica visita = visitaRepository.findById(visitaId)
                .orElseThrow(() -> new ResourceNotFoundException("Visita no encontrada"));
        if (!visita.getAgronomo().getId().equals(agronomo.getId())) {
            throw new IllegalArgumentException("No tienes permisos sobre esta visita");
        }
        return visita;
    }

    private void validarAccesoVisita(VisitaTecnica visita, Usuario usuario) {
        boolean esAgronomo = visita.getAgronomo().getId().equals(usuario.getId());
        boolean esAgricultor = visita.getAgricultor().getId().equals(usuario.getId());
        if (!esAgronomo && !esAgricultor) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tienes acceso a las evidencias de esta visita");
        }
    }

    private VisitaImagenResponse toImagenResponse(VisitaImagen img) {
        VisitaImagenResponse r = new VisitaImagenResponse();
        r.setId(img.getId());
        r.setImagenUrl(img.urlDescarga());
        r.setNotas(img.getNotas());
        if (img.getLote() != null) {
            r.setLoteId(img.getLote().getId());
            r.setLoteNombre(img.getLote().getNombre());
        }
        if (img.getAnalisis() != null) {
            r.setAnalisisId(img.getAnalisis().getId());
            r.setEnfermedadDetectada(img.getAnalisis().getNombreEnfermedad());
            r.setConfianza(img.getAnalisis().getConfianza());
            r.setTieneEnfermedad(img.getAnalisis().isTieneEnfermedad());
        }
        r.setCreatedAt(img.getCreatedAt());
        return r;
    }

    public static class ArchivoImagenResponse {
        private final Resource resource;
        private final String mediaType;
        private final long contentLength;

        public ArchivoImagenResponse(Resource resource, String mediaType, long contentLength) {
            this.resource = resource;
            this.mediaType = mediaType;
            this.contentLength = contentLength;
        }

        public Resource getResource() { return resource; }
        public String getMediaType() { return mediaType; }
        public long getContentLength() { return contentLength; }
    }

    private static class ByteArrayMultipartFile implements MultipartFile {
        private final byte[] bytes;
        private final String name;
        private final String contentType;

        public ByteArrayMultipartFile(byte[] bytes, String name, String contentType) {
            this.bytes = bytes;
            this.name = name;
            this.contentType = contentType;
        }

        @Override public String getName() { return "imagen"; }
        @Override public String getOriginalFilename() { return name; }
        @Override public String getContentType() { return contentType; }
        @Override public boolean isEmpty() { return bytes == null || bytes.length == 0; }
        @Override public long getSize() { return bytes.length; }
        @Override public byte[] getBytes() { return bytes; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(bytes); }
        @Override public void transferTo(File dest) throws IOException, IllegalStateException {
            Files.write(dest.toPath(), bytes);
        }
    }
}
