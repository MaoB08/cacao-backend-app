package com.cacaoscan.backend.service;

import com.cacaoscan.backend.dto.PerfilResponse;
import com.cacaoscan.backend.dto.PerfilUpdateRequest;
import com.cacaoscan.backend.model.EstadoVisita;
import com.cacaoscan.backend.model.Rol;
import com.cacaoscan.backend.model.Usuario;
import com.cacaoscan.backend.repository.AgronomoFincaRepository;
import com.cacaoscan.backend.repository.LoteRepository;
import com.cacaoscan.backend.repository.UsuarioRepository;
import com.cacaoscan.backend.repository.VisitaTecnicaRepository;
import com.cacaoscan.backend.util.ImageValidationUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

@Service
public class PerfilService {

    private final UsuarioRepository usuarioRepository;

    @Value("${app.uploads.dir:uploads}")
    private String uploadsDir;

    @Value("${app.base-url:http://localhost:8080}")
    private String baseUrl;

    private com.cacaoscan.backend.repository.DiagnosticoRepository diagnosticoRepository;
    private LoteRepository loteRepository;
    private AgronomoFincaRepository agronomoFincaRepository;
    private VisitaTecnicaRepository visitaRepository;

    public PerfilService(UsuarioRepository usuarioRepository) {
        this.usuarioRepository = usuarioRepository;
    }

    public PerfilService(UsuarioRepository usuarioRepository,
                         com.cacaoscan.backend.repository.DiagnosticoRepository diagnosticoRepository) {
        this.usuarioRepository = usuarioRepository;
        this.diagnosticoRepository = diagnosticoRepository;
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PerfilService(UsuarioRepository usuarioRepository,
                         com.cacaoscan.backend.repository.DiagnosticoRepository diagnosticoRepository,
                         LoteRepository loteRepository,
                         AgronomoFincaRepository agronomoFincaRepository,
                         VisitaTecnicaRepository visitaRepository) {
        this(usuarioRepository, diagnosticoRepository);
        this.loteRepository = loteRepository;
        this.agronomoFincaRepository = agronomoFincaRepository;
        this.visitaRepository = visitaRepository;
    }

    /**
     * Obtiene el perfil completo del usuario autenticado.
     */
    public PerfilResponse getPerfil(String email) {
        Usuario usuario = usuarioRepository.findByIdentificador(email)
                .orElseThrow(() -> new IllegalArgumentException("usuario_no_encontrado"));

        PerfilResponse response = new PerfilResponse();
        response.setId(usuario.getId());
        response.setNombre(usuario.getNombre());
        response.setEmail(usuario.getEmail());
        response.setTelefono(usuario.getTelefono());
        response.setFotoPerfil(usuario.getFotoPerfilUrl());
        response.setNotificacionesActivas(usuario.isNotificacionesActivas());
        response.setVersionApp("1.0.0");

        // Finca info
        PerfilResponse.FincaInfo finca = new PerfilResponse.FincaInfo(
                usuario.getNombreFinca(),
                usuario.getDepartamento(),
                usuario.getMunicipio(),
                usuario.getHectareas()
        );
        response.setFinca(finca);

        // Calcular estadísticas reales a partir de los diagnósticos persistidos del usuario
        PerfilResponse.EstadisticasInfo stats;
        if (diagnosticoRepository != null) {
            long total = diagnosticoRepository.countByUsuarioId(usuario.getId());
            if (total > 0) {
                long sanas = diagnosticoRepository.countSanasByUsuarioId(usuario.getId());
                int porcentaje = (int) Math.round(((double) sanas / total) * 100);
                String etiqueta;
                if (porcentaje >= 80) etiqueta = "Excelente";
                else if (porcentaje >= 60) etiqueta = "Bueno";
                else if (porcentaje >= 40) etiqueta = "Alerta";
                else etiqueta = "Crítico";
                stats = new PerfilResponse.EstadisticasInfo((int) total, porcentaje, etiqueta);
            } else {
                stats = new PerfilResponse.EstadisticasInfo(0, 0, "Sin diagnósticos registrados");
            }
        } else {
            stats = new PerfilResponse.EstadisticasInfo(0, 0, "Sin diagnósticos registrados");
        }
        response.setEstadisticas(stats);
        response.setRol(usuario.getRol() != null ? usuario.getRol().name() : null);
        response.setResumenCampo(calcularResumenCampo(usuario));

        return response;
    }

    private PerfilResponse.ResumenCampo calcularResumenCampo(Usuario usuario) {
        PerfilResponse.ResumenCampo resumen = new PerfilResponse.ResumenCampo();
        if (usuario.getRol() == Rol.AGRICULTOR && loteRepository != null) {
            java.math.BigDecimal area = loteRepository.sumAreaHectareasByUsuarioId(usuario.getId());
            resumen.setHectareasLotes(area != null ? area.setScale(2, java.math.RoundingMode.HALF_UP) : java.math.BigDecimal.ZERO);
            resumen.setTotalLotes(loteRepository.countByUsuarioId(usuario.getId()));
        } else if (usuario.getRol() == Rol.EXPERTO && agronomoFincaRepository != null && visitaRepository != null) {
            resumen.setFincasAsignadas(agronomoFincaRepository.countFincasActivasByAgronomo(usuario));
            resumen.setVisitasPendientes(
                    visitaRepository.countByAgronomoAndEstado(usuario, EstadoVisita.PROGRAMADA)
                    + visitaRepository.countByAgronomoAndEstado(usuario, EstadoVisita.EN_CURSO));
            resumen.setVisitasCompletadas(visitaRepository.countByAgronomoAndEstado(usuario, EstadoVisita.COMPLETADA));
        }
        return resumen;
    }

    /**
     * Actualiza parcialmente el perfil del usuario.
     */
    @Transactional
    public PerfilResponse updatePerfil(String email, PerfilUpdateRequest request) {
        Usuario usuario = usuarioRepository.findByIdentificador(email)
                .orElseThrow(() -> new IllegalArgumentException("usuario_no_encontrado"));

        if (request.getNombre() != null) {
            usuario.setNombre(request.getNombre());
        }
        if (request.getTelefono() != null) {
            usuario.setTelefono(request.getTelefono());
        }
        if (request.getNotificacionesActivas() != null) {
            usuario.setNotificacionesActivas(request.getNotificacionesActivas());
        }
        if (request.getFinca() != null) {
            PerfilUpdateRequest.FincaUpdate finca = request.getFinca();
            if (finca.getNombre() != null) usuario.setNombreFinca(finca.getNombre());
            if (finca.getDepartamento() != null) usuario.setDepartamento(finca.getDepartamento());
            if (finca.getMunicipio() != null) usuario.setMunicipio(finca.getMunicipio());
            if (finca.getHectareas() != null) usuario.setHectareas(finca.getHectareas());
        }

        usuarioRepository.save(usuario);
        return getPerfil(email);
    }

    /**
     * Actualiza la foto de perfil del usuario.
     */
    @Transactional
    public String updateFoto(String email, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("archivo_vacio");
        }
        if (file.getSize() > ImageValidationUtils.MAX_IMAGE_SIZE_BYTES) {
            throw new IllegalArgumentException("archivo_muy_grande");
        }
        String contentType = file.getContentType();
        if (contentType == null || !ImageValidationUtils.ALLOWED_IMAGE_MIME_TYPES.contains(contentType.toLowerCase())) {
            throw new IllegalArgumentException("tipo_archivo_no_permitido");
        }

        byte[] imageBytes;
        try {
            imageBytes = file.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("archivo_invalido");
        }
        String detectedType = ImageValidationUtils.detectImageType(imageBytes);
        if (detectedType == null || !contentType.equalsIgnoreCase(detectedType)
                || !ImageValidationUtils.isDecodableImage(imageBytes, detectedType)) {
            throw new IllegalArgumentException("tipo_archivo_no_permitido");
        }

        Usuario usuario = usuarioRepository.findByIdentificador(email)
                .orElseThrow(() -> new IllegalArgumentException("usuario_no_encontrado"));

        try {
            // Crear directorio de uploads si no existe
            Path uploadPath = Paths.get(uploadsDir, "perfil");
            Files.createDirectories(uploadPath);

            // Eliminar fotos previas del usuario si existen
            String userPrefix = usuario.getId().toString();
            try (var stream = Files.list(uploadPath)) {
                stream.filter(p -> p.getFileName().toString().startsWith(userPrefix))
                      .forEach(p -> {
                          try {
                              Files.deleteIfExists(p);
                          } catch (IOException ignored) {}
                      });
            }

            // Generar nombre seguro para el archivo basado en el tipo detectado real
            String extension = ImageValidationUtils.getSafeExtension(detectedType);
            String fileName = userPrefix + extension;
            Path filePath = uploadPath.resolve(fileName);

            // Guardar archivo
            Files.write(filePath, imageBytes);

            // Actualizar URL en la base de datos
            String fotoUrl = baseUrl + "/uploads/perfil/" + fileName;
            usuario.setFotoPerfilUrl(fotoUrl);
            usuarioRepository.save(usuario);

            return fotoUrl;
        } catch (IOException e) {
            throw new RuntimeException("Error al guardar la foto de perfil", e);
        }
    }
}
