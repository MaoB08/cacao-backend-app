package com.cacaoscan.backend.service;

import com.cacaoscan.backend.dto.DiagnosticoDTOs.*;
import com.cacaoscan.backend.model.Diagnostico;
import com.cacaoscan.backend.model.Usuario;
import com.cacaoscan.backend.repository.DiagnosticoRepository;
import com.cacaoscan.backend.repository.UsuarioRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DiagnosticoServiceTest {

    @Mock
    private DiagnosticoRepository diagnosticoRepository;

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private MlServiceClient mlServiceClient;

    private ObjectMapper objectMapper;
    private DiagnosticoService diagnosticoService;

    private static final byte[] VALID_JPEG_BYTES = createValidImageBytes("jpg");
    private static final byte[] VALID_PNG_BYTES = createValidImageBytes("png");

    private static byte[] createValidImageBytes(String format) {
        try {
            BufferedImage img = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(img, format, baos);
            return baos.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /** Las pruebas no deben dejar archivos en la carpeta real de fotos. */
    @TempDir
    Path uploadsTemporal;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        diagnosticoService = new DiagnosticoService(
                diagnosticoRepository,
                usuarioRepository,
                objectMapper,
                mlServiceClient
        );
        ReflectionTestUtils.setField(diagnosticoService, "uploadsDir", uploadsTemporal.toString());
    }

    @Test
    @DisplayName("procesarAnalisisIA exitoso con predicción monilia_m1")
    void testProcesarAnalisisIaExitoso() {
        MockMultipartFile file = new MockMultipartFile(
                "imagen",
                "mazorca_test.jpg",
                "image/jpeg",
                VALID_JPEG_BYTES
        );

        MlPredictionResponse mlResponse = new MlPredictionResponse();
        mlResponse.setRequestId("req-123");
        mlResponse.setModelVersion("monilia-mobilenet_v3_large-0.1.0");
        mlResponse.setStatus("ok");

        MlPredictionItem top = new MlPredictionItem();
        top.setClassCode("monilia_m1");
        top.setLabel("Moniliasis etapa inicial");
        top.setProbability(0.875);
        mlResponse.setTopPrediction(top);
        mlResponse.setPredictions(List.of(top));

        when(mlServiceClient.predict(any(), anyString())).thenReturn(mlResponse);

        DiagnosticoResponse response = diagnosticoService.procesarAnalisisIA(file, "agricultor@cultivia.com");

        assertNotNull(response);
        assertEquals("monilia_m1", response.getCodigoClase());
        assertEquals(0.875, response.getProbabilidad());
        assertEquals("87.5%", response.getConfianza());
        assertEquals("monilia-mobilenet_v3_large-0.1.0", response.getModelVersion());
        assertTrue(response.isTieneEnfermedad());
        assertTrue(response.isConcluyente());
        assertEquals("Moniliasis — Etapa inicial", response.getNombreEnfermedad());
        assertFalse(response.getRecomendaciones().isEmpty());
    }

    @Test
    @DisplayName("procesarAnalisisIA con mazorca sana")
    void testProcesarAnalisisIaSana() {
        MockMultipartFile file = new MockMultipartFile(
                "imagen",
                "sana.png",
                "image/png",
                VALID_PNG_BYTES
        );

        MlPredictionResponse mlResponse = new MlPredictionResponse();
        mlResponse.setRequestId("req-456");
        mlResponse.setModelVersion("monilia-mobilenet_v3_large-0.1.0");
        mlResponse.setStatus("ok");

        MlPredictionItem top = new MlPredictionItem();
        top.setClassCode("healthy");
        top.setLabel("Mazorca sana");
        top.setProbability(0.962);
        mlResponse.setTopPrediction(top);
        mlResponse.setPredictions(List.of(top));

        when(mlServiceClient.predict(any(), anyString())).thenReturn(mlResponse);

        DiagnosticoResponse response = diagnosticoService.procesarAnalisisIA(file, "agricultor@cultivia.com");

        assertNotNull(response);
        assertEquals("healthy", response.getCodigoClase());
        assertFalse(response.isTieneEnfermedad());
        assertEquals("Mazorca Sana", response.getNombreEnfermedad());
        assertEquals("Nula", response.getSeveridad());
    }

    @Test
    @DisplayName("procesarAnalisisIA rechaza archivo vacío")
    void testRechazaArchivoVacio() {
        MockMultipartFile emptyFile = new MockMultipartFile(
                "imagen",
                "empty.jpg",
                "image/jpeg",
                new byte[0]
        );

        assertThrows(ResponseStatusException.class, () ->
                diagnosticoService.procesarAnalisisIA(emptyFile, "user@test.com"));
        verifyNoInteractions(mlServiceClient);
    }

    @Test
    @DisplayName("procesarAnalisisIA rechaza MIME falsificado con magic bytes inválidos")
    void testRechazaFirmaInvalidaMimeFalsificado() {
        MockMultipartFile fakeFile = new MockMultipartFile(
                "imagen",
                "fake.jpg",
                "image/jpeg",
                new byte[]{1, 2, 3, 4, 5, 6, 7, 8} // no son magic bytes de JPEG
        );

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                diagnosticoService.procesarAnalisisIA(fakeFile, "user@test.com"));
        assertEquals(org.springframework.http.HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verifyNoInteractions(mlServiceClient);
    }

    @Test
    @DisplayName("guardarDiagnostico persiste campos de trazabilidad ML")
    void testGuardarDiagnostico() {
        Usuario usuario = new Usuario();
        usuario.setId(UUID.randomUUID());
        usuario.setEmail("user@test.com");

        when(usuarioRepository.findByIdentificador("user@test.com")).thenReturn(Optional.of(usuario));
        when(diagnosticoRepository.save(any(Diagnostico.class))).thenAnswer(invocation -> {
            Diagnostico d = invocation.getArgument(0);
            d.setId(UUID.randomUUID());
            return d;
        });

        DiagnosticoResponse dto = new DiagnosticoResponse();
        dto.setCodigoClase("monilia_m2");
        dto.setProbabilidad(0.82);
        dto.setModelVersion("monilia-mobilenet_v3_large-0.1.0");
        dto.setConcluyente(true);
        dto.setTieneEnfermedad(true);
        dto.setNombreEnfermedad("Moniliasis — Etapa intermedia");
        dto.setConfianza("82.0%");
        dto.setSeveridad("Media");
        dto.setRecomendaciones(List.of(new RecomendacionItem("1", "rojo", "Retirar", "Corte el fruto")));

        DiagnosticoResponse saved = diagnosticoService.guardarDiagnostico(dto, "user@test.com");

        assertNotNull(saved);
        assertEquals("monilia_m2", saved.getCodigoClase());
        assertEquals(0.82, saved.getProbabilidad());
        assertEquals("monilia-mobilenet_v3_large-0.1.0", saved.getModelVersion());
        verify(diagnosticoRepository).save(any(Diagnostico.class));
    }

    @Test
    @DisplayName("procesarAnalisisIA rechaza archivo corrupto aunque tenga firma JPEG")
    void testRechazaArchivoCorruptoConCabeceraJpeg() {
        MockMultipartFile corruptJpeg = new MockMultipartFile(
                "imagen",
                "corrupt.jpg",
                "image/jpeg",
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x01, 0x02, 0x03, 0x04}
        );

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                diagnosticoService.procesarAnalisisIA(corruptJpeg, "user@test.com"));
        assertEquals(org.springframework.http.HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verifyNoInteractions(mlServiceClient);
    }

    @Test
    @DisplayName("obtenerArchivoImagen rechaza acceso de otro usuario con 403")
    void testRechazaAccesoImagenDiagnosticoAjeno() {
        Usuario atacante = new Usuario();
        atacante.setId(UUID.randomUUID());
        Usuario dueno = new Usuario();
        dueno.setId(UUID.randomUUID());

        Diagnostico diag = new Diagnostico();
        diag.setId(UUID.randomUUID());
        diag.setUsuario(dueno);

        String fileName = dueno.getId() + "_req1.jpg";
        when(usuarioRepository.findByIdentificador("atacante@test.com")).thenReturn(Optional.of(atacante));
        when(diagnosticoRepository.findFirstByImagenUrlEndingWith("/" + fileName)).thenReturn(Optional.of(diag));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                diagnosticoService.obtenerArchivoImagen(fileName, "atacante@test.com", true));
        assertEquals(org.springframework.http.HttpStatus.FORBIDDEN, ex.getStatusCode());
    }

    @Test
    @DisplayName("obtenerDiagnostico: el dueño lo recibe, otro usuario no, y uno inexistente da 404")
    void testObtenerDiagnosticoRespetaPropietario() {
        Usuario duenio = new Usuario();
        duenio.setId(UUID.randomUUID());
        Usuario otro = new Usuario();
        otro.setId(UUID.randomUUID());
        Diagnostico diag = new Diagnostico();
        diag.setId(UUID.randomUUID());
        diag.setUsuario(duenio);
        diag.setCodigoClase("monilia_m3");
        UUID inexistente = UUID.randomUUID();

        when(usuarioRepository.findByIdentificador("duenio@test.com")).thenReturn(Optional.of(duenio));
        when(usuarioRepository.findByIdentificador("otro@test.com")).thenReturn(Optional.of(otro));
        when(diagnosticoRepository.findById(diag.getId())).thenReturn(Optional.of(diag));
        when(diagnosticoRepository.findById(inexistente)).thenReturn(Optional.empty());

        assertEquals("monilia_m3", diagnosticoService.obtenerDiagnostico(diag.getId(), "duenio@test.com").getCodigoClase());
        assertEquals(403, assertThrows(ResponseStatusException.class,
                () -> diagnosticoService.obtenerDiagnostico(diag.getId(), "otro@test.com")).getStatusCode().value());
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> diagnosticoService.obtenerDiagnostico(inexistente, "duenio@test.com")).getStatusCode().value());
    }
}
