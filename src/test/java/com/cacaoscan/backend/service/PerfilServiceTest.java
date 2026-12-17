package com.cacaoscan.backend.service;

import com.cacaoscan.backend.dto.PerfilResponse;
import com.cacaoscan.backend.model.EstadoVisita;
import com.cacaoscan.backend.model.Rol;
import com.cacaoscan.backend.model.Usuario;
import com.cacaoscan.backend.repository.AgronomoFincaRepository;
import com.cacaoscan.backend.repository.DiagnosticoRepository;
import com.cacaoscan.backend.repository.LoteRepository;
import com.cacaoscan.backend.repository.UsuarioRepository;
import com.cacaoscan.backend.repository.VisitaTecnicaRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PerfilServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void rejectsPngMimeTypeWhenFileBytesAreNotPng() {
        UsuarioRepository repository = mock(UsuarioRepository.class);
        PerfilService service = new PerfilService(repository);
        ReflectionTestUtils.setField(service, "uploadsDir", tempDir.toString());
        MockMultipartFile forgedPng = new MockMultipartFile(
                "foto", "avatar.png", "image/png", "not a png image".getBytes());

        assertThrows(IllegalArgumentException.class, () -> service.updateFoto("user@example.com", forgedPng));
        verify(repository, never()).findByIdentificador("user@example.com");
    }

    @Test
    void rejectsUnsupportedImageSignature() {
        UsuarioRepository repository = mock(UsuarioRepository.class);
        PerfilService service = new PerfilService(repository);
        ReflectionTestUtils.setField(service, "uploadsDir", tempDir.toString());
        MockMultipartFile unsupported = new MockMultipartFile(
                "foto", "avatar.jpg", "image/jpeg", "<script>alert(1)</script>".getBytes());

        assertThrows(IllegalArgumentException.class, () -> service.updateFoto("user@example.com", unsupported));
        verify(repository, never()).findByIdentificador("user@example.com");
    }

    private Usuario usuarioConRol(Rol rol) {
        Usuario u = new Usuario();
        u.setId(UUID.randomUUID());
        u.setNombre("Prueba");
        u.setRol(rol);
        return u;
    }

    @Test
    void perfilAgricultorIncluyeAreaRealDeLotes() {
        UsuarioRepository repository = mock(UsuarioRepository.class);
        DiagnosticoRepository diagnosticos = mock(DiagnosticoRepository.class);
        LoteRepository lotes = mock(LoteRepository.class);
        Usuario agricultor = usuarioConRol(Rol.AGRICULTOR);
        when(repository.findByIdentificador("a@x.com")).thenReturn(Optional.of(agricultor));
        when(lotes.sumAreaHectareasByUsuarioId(agricultor.getId())).thenReturn(new BigDecimal("2.5"));
        when(lotes.countByUsuarioId(agricultor.getId())).thenReturn(1L);

        PerfilService service = new PerfilService(repository, diagnosticos, lotes,
                mock(AgronomoFincaRepository.class), mock(VisitaTecnicaRepository.class));
        PerfilResponse perfil = service.getPerfil("a@x.com");

        assertEquals("AGRICULTOR", perfil.getRol());
        assertEquals(new BigDecimal("2.50"), perfil.getResumenCampo().getHectareasLotes());
        assertEquals(1, perfil.getResumenCampo().getTotalLotes());
        assertEquals(0, perfil.getEstadisticas().getTotalAnalisis());
        assertEquals(0, perfil.getEstadisticas().getEstadoSaludPorcentaje());
    }

    @Test
    void perfilExpertoIncluyeFincasYVisitas() {
        UsuarioRepository repository = mock(UsuarioRepository.class);
        AgronomoFincaRepository asignaciones = mock(AgronomoFincaRepository.class);
        VisitaTecnicaRepository visitas = mock(VisitaTecnicaRepository.class);
        Usuario experto = usuarioConRol(Rol.EXPERTO);
        when(repository.findByIdentificador("e@x.com")).thenReturn(Optional.of(experto));
        when(asignaciones.countFincasActivasByAgronomo(experto)).thenReturn(5L);
        when(visitas.countByAgronomoAndEstado(experto, EstadoVisita.PROGRAMADA)).thenReturn(1L);
        when(visitas.countByAgronomoAndEstado(experto, EstadoVisita.EN_CURSO)).thenReturn(3L);
        when(visitas.countByAgronomoAndEstado(experto, EstadoVisita.COMPLETADA)).thenReturn(3L);

        PerfilService service = new PerfilService(repository, mock(DiagnosticoRepository.class),
                mock(LoteRepository.class), asignaciones, visitas);
        PerfilResponse.ResumenCampo resumen = service.getPerfil("e@x.com").getResumenCampo();

        assertEquals(5, resumen.getFincasAsignadas());
        assertEquals(4, resumen.getVisitasPendientes());
        assertEquals(3, resumen.getVisitasCompletadas());
        assertEquals(BigDecimal.ZERO, resumen.getHectareasLotes());
    }
}
