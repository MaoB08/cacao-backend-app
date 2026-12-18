package com.cacaoscan.backend.controller;

import com.cacaoscan.backend.dto.DiagnosticoDTOs.*;
import com.cacaoscan.backend.service.DiagnosticoService;
import com.cacaoscan.backend.service.VisitaImagenService.ArchivoImagenResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/diagnosticos")
@Tag(name = "Diagnósticos IA", description = "Endpoints para análisis por Red Neuronal y gestión de historial de diagnósticos de cacao")
public class DiagnosticoController {

    private final DiagnosticoService diagnosticoService;

    public DiagnosticoController(DiagnosticoService diagnosticoService) {
        this.diagnosticoService = diagnosticoService;
    }

    @PostMapping(value = "/analizar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Analizar Imagen con Red Neuronal",
               description = "Recibe la fotografía de la mazorca como archivo multipart y la envía al modelo de clasificación")
    public ResponseEntity<DiagnosticoResponse> analizarImagen(
            @RequestParam("imagen") MultipartFile imagen,
            Principal principal) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "No autorizado");
        }
        DiagnosticoResponse response = diagnosticoService.procesarAnalisisIA(imagen, principal.getName());
        return ResponseEntity.ok(response);
    }

    @PostMapping
    @Operation(summary = "Guardar Diagnóstico en Historial", description = "Persiste el resultado del diagnóstico en la base de datos de la finca del usuario")
    public ResponseEntity<DiagnosticoResponse> guardarDiagnostico(@RequestBody DiagnosticoResponse dto, Principal principal) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "No autorizado");
        }
        DiagnosticoResponse saved = diagnosticoService.guardarDiagnostico(dto, principal.getName());
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping
    @Operation(summary = "Obtener Historial de Diagnósticos", description = "Diagnósticos del usuario por páginas, del más reciente al más antiguo")
    public ResponseEntity<Page<DiagnosticoResponse>> obtenerHistorial(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Principal principal) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "No autorizado");
        }
        return ResponseEntity.ok(diagnosticoService.obtenerHistorialUsuario(principal.getName(), page, size));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Obtener un diagnóstico", description = "Devuelve un diagnóstico guardado a su propietario o al agrónomo asignado")
    public ResponseEntity<DiagnosticoResponse> obtenerDiagnostico(@PathVariable UUID id, Principal principal) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "No autorizado");
        }
        return ResponseEntity.ok(diagnosticoService.obtenerDiagnostico(id, principal.getName()));
    }

    @GetMapping("/{id}/imagen")
    @Operation(summary = "Obtener imagen de diagnóstico", description = "Descarga de forma autenticada la imagen asociada a un diagnóstico autorizado")
    public ResponseEntity<Resource> obtenerImagenDiagnostico(@PathVariable UUID id, Principal principal) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "No autorizado");
        }
        ArchivoImagenResponse resp = diagnosticoService.obtenerImagenPorDiagnostico(id, principal.getName());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, resp.getMediaType())
                .header(HttpHeaders.CONTENT_LENGTH, String.valueOf(resp.getContentLength()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + id + "\"")
                .body(resp.getResource());
    }

    @GetMapping("/archivo/{fileName}")
    @Operation(summary = "Obtener archivo de imagen de diagnóstico", description = "Sirve de forma autenticada la fotografía de un diagnóstico para su propietario o agrónomo asignado")
    public ResponseEntity<Resource> obtenerArchivo(@PathVariable String fileName,
                                                   @RequestParam(defaultValue = "false") boolean miniatura,
                                                   Principal principal) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "No autorizado");
        }
        ArchivoImagenResponse resp = diagnosticoService.obtenerArchivoImagen(fileName, principal.getName(), miniatura);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, resp.getMediaType())
                .header(HttpHeaders.CONTENT_LENGTH, String.valueOf(resp.getContentLength()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + fileName + "\"")
                .body(resp.getResource());
    }
}
