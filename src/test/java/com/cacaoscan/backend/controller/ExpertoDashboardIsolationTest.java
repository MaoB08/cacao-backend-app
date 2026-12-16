package com.cacaoscan.backend.controller;

import com.cacaoscan.backend.dto.ExpertoDashboardResponse;
import com.cacaoscan.backend.model.Diagnostico;
import com.cacaoscan.backend.model.Rol;
import com.cacaoscan.backend.model.Usuario;
import com.cacaoscan.backend.repository.AgronomoFincaRepository;
import com.cacaoscan.backend.repository.ChatRepository;
import com.cacaoscan.backend.repository.DiagnosticoRepository;
import com.cacaoscan.backend.repository.UsuarioRepository;
import com.cacaoscan.backend.service.AgricultorVisitaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;

import java.security.Principal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

public class ExpertoDashboardIsolationTest {

    private UsuarioRepository usuarioRepository;
    private DiagnosticoRepository diagnosticoRepository;
    private ChatRepository chatRepository;
    private AgricultorVisitaService agricultorVisitaService;
    private AgronomoFincaRepository agronomoFincaRepository;
    private DashboardController controller;

    @BeforeEach
    void setUp() {
        usuarioRepository = mock(UsuarioRepository.class);
        diagnosticoRepository = mock(DiagnosticoRepository.class);
        chatRepository = mock(ChatRepository.class);
        agricultorVisitaService = mock(AgricultorVisitaService.class);
        agronomoFincaRepository = mock(AgronomoFincaRepository.class);

        controller = new DashboardController(
                usuarioRepository,
                diagnosticoRepository,
                chatRepository,
                agricultorVisitaService,
                agronomoFincaRepository
        );
    }

    @Test
    void testExpertoDashboard_ZeroAssignments_ReturnsZeroKpisAndNoFallback() {
        Usuario experto = new Usuario();
        experto.setId(UUID.randomUUID());
        experto.setNombre("Ing. Carlos Sin Fincas");
        experto.setEmail("carlos@cacaoscan.com");
        experto.setRol(Rol.EXPERTO);

        when(usuarioRepository.findByIdentificador("carlos@cacaoscan.com")).thenReturn(Optional.of(experto));
        when(agronomoFincaRepository.countAgricultoresAsignados(experto)).thenReturn(0L);
        when(diagnosticoRepository.countPendientesByAgronomo(experto)).thenReturn(0L);
        when(diagnosticoRepository.countAlertasByAgronomo(experto)).thenReturn(0L);
        when(diagnosticoRepository.findTop10PendientesByAgronomo(eq(experto), any(PageRequest.class)))
                .thenReturn(Collections.emptyList());

        Principal principal = () -> "carlos@cacaoscan.com";
        ResponseEntity<ExpertoDashboardResponse> response = controller.getExpertoDashboard(principal);

        assertNotNull(response.getBody());
        assertEquals(0, response.getBody().kpis().agricultoresAsignados());
        assertEquals(0, response.getBody().kpis().diagnosticosPendientes());
        assertEquals(0, response.getBody().kpis().alertasActivas());
        assertTrue(response.getBody().diagnosticosPendientesRevision().isEmpty());

        // Verificar que NUNCA se llamó al fallback global de chatRepository ni diagnosticos globales
        verify(chatRepository, never()).countTotalUniqueAgricultores();
        verify(diagnosticoRepository, never()).countByTieneEnfermedadTrue();
        verify(diagnosticoRepository, never()).findTop10ByTieneEnfermedadTrueOrderByCreatedAtDesc();
    }

    @Test
    void testExpertoDashboard_IsolationBetweenTwoExperts() {
        Usuario experto1 = new Usuario();
        experto1.setId(UUID.randomUUID());
        experto1.setNombre("Ing. Experto 1");
        experto1.setEmail("exp1@cacao.com");
        experto1.setRol(Rol.EXPERTO);

        Usuario experto2 = new Usuario();
        experto2.setId(UUID.randomUUID());
        experto2.setNombre("Ing. Experto 2");
        experto2.setEmail("exp2@cacao.com");
        experto2.setRol(Rol.EXPERTO);

        Usuario agricultor1 = new Usuario();
        agricultor1.setId(UUID.randomUUID());
        agricultor1.setNombre("Agricultor Pedro");
        agricultor1.setNombreFinca("Finca Pedro");

        Diagnostico d1 = new Diagnostico();
        d1.setId(UUID.randomUUID());
        d1.setUsuario(agricultor1);
        d1.setNombreEnfermedad("Moniliasis — Etapa intermedia");
        d1.setSeveridad("Alta");
        d1.setCreatedAt(LocalDateTime.now());
        d1.setImagenUrl("https://img.cacao/d1.jpg");

        // Configuración mock para Experto 1
        when(usuarioRepository.findByIdentificador("exp1@cacao.com")).thenReturn(Optional.of(experto1));
        when(agronomoFincaRepository.countAgricultoresAsignados(experto1)).thenReturn(1L);
        when(diagnosticoRepository.countPendientesByAgronomo(experto1)).thenReturn(1L);
        when(diagnosticoRepository.countAlertasByAgronomo(experto1)).thenReturn(1L);
        when(diagnosticoRepository.findTop10PendientesByAgronomo(eq(experto1), any(PageRequest.class)))
                .thenReturn(List.of(d1));

        // Configuración mock para Experto 2 (sin relaciones)
        when(usuarioRepository.findByIdentificador("exp2@cacao.com")).thenReturn(Optional.of(experto2));
        when(agronomoFincaRepository.countAgricultoresAsignados(experto2)).thenReturn(0L);
        when(diagnosticoRepository.countPendientesByAgronomo(experto2)).thenReturn(0L);
        when(diagnosticoRepository.countAlertasByAgronomo(experto2)).thenReturn(0L);
        when(diagnosticoRepository.findTop10PendientesByAgronomo(eq(experto2), any(PageRequest.class)))
                .thenReturn(Collections.emptyList());

        // Consulta Experto 1
        ResponseEntity<ExpertoDashboardResponse> resp1 = controller.getExpertoDashboard(() -> "exp1@cacao.com");
        assertEquals(1, resp1.getBody().kpis().agricultoresAsignados());
        assertEquals(1, resp1.getBody().kpis().diagnosticosPendientes());
        assertEquals(1, resp1.getBody().diagnosticosPendientesRevision().size());
        assertEquals("Agricultor Pedro", resp1.getBody().diagnosticosPendientesRevision().get(0).agricultor());

        // Consulta Experto 2
        ResponseEntity<ExpertoDashboardResponse> resp2 = controller.getExpertoDashboard(() -> "exp2@cacao.com");
        assertEquals(0, resp2.getBody().kpis().agricultoresAsignados());
        assertEquals(0, resp2.getBody().kpis().diagnosticosPendientes());
        assertEquals(0, resp2.getBody().diagnosticosPendientesRevision().size());
    }
}
