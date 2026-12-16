package com.cacaoscan.backend.service;

import com.cacaoscan.backend.model.AgronomoFinca;
import com.cacaoscan.backend.model.Finca;
import com.cacaoscan.backend.model.Rol;
import com.cacaoscan.backend.model.Usuario;
import com.cacaoscan.backend.repository.AgronomoFincaRepository;
import com.cacaoscan.backend.repository.FincaRepository;
import com.cacaoscan.backend.repository.UsuarioRepository;
import com.cacaoscan.backend.service.AgronomoFincaService.AsignacionFincaResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AgronomoFincaAdminTest {

    private AgronomoFincaRepository agronomoFincaRepository;
    private FincaRepository fincaRepository;
    private UsuarioRepository usuarioRepository;
    private AgronomoFincaService service;

    private Usuario admin;
    private Usuario agronomo;
    private Usuario agricultor;
    private Finca finca;

    @BeforeEach
    void setUp() {
        agronomoFincaRepository = mock(AgronomoFincaRepository.class);
        fincaRepository = mock(FincaRepository.class);
        usuarioRepository = mock(UsuarioRepository.class);
        service = new AgronomoFincaService(agronomoFincaRepository, fincaRepository, usuarioRepository);

        admin = new Usuario();
        admin.setId(UUID.randomUUID());
        admin.setNombre("Admin CultivIA");
        admin.setEmail("admin@cacao.com");
        admin.setRol(Rol.ADMIN);

        agronomo = new Usuario();
        agronomo.setId(UUID.randomUUID());
        agronomo.setNombre("Ing. Carlos");
        agronomo.setEmail("experto@cacao.com");
        agronomo.setRol(Rol.EXPERTO);

        agricultor = new Usuario();
        agricultor.setId(UUID.randomUUID());
        agricultor.setNombre("Pedro");
        agricultor.setEmail("pedro@cacao.com");
        agricultor.setRol(Rol.AGRICULTOR);

        finca = new Finca();
        finca.setId(UUID.randomUUID());
        finca.setNombre("Finca El Roble");
        finca.setUsuario(agricultor);
        finca.setActiva(true);
    }

    @Test
    @DisplayName("Admin asigna finca a agrónomo y registra quién realizó el cambio")
    void adminAsignaFincaConAuditoria() {
        when(usuarioRepository.findByIdentificador("admin@cacao.com")).thenReturn(Optional.of(admin));
        when(usuarioRepository.findById(agronomo.getId())).thenReturn(Optional.of(agronomo));
        when(fincaRepository.findById(finca.getId())).thenReturn(Optional.of(finca));
        when(agronomoFincaRepository.findByAgronomoAndFinca(agronomo, finca)).thenReturn(Optional.empty());
        when(agronomoFincaRepository.save(any(AgronomoFinca.class))).thenAnswer(inv -> {
            AgronomoFinca af = inv.getArgument(0);
            af.setId(UUID.randomUUID());
            return af;
        });

        AsignacionFincaResponse resp = service.asignarFinca(agronomo.getId(), finca.getId(), "admin@cacao.com");

        assertTrue(resp.isActiva());
        assertEquals(admin.getId(), resp.getAsignadoPorId());
        assertEquals(agronomo.getId(), resp.getAgronomoId());
        assertEquals(finca.getId(), resp.getFincaId());
    }

    @Test
    @DisplayName("Usuario no administrador es rechazado con 403 Forbidden")
    void noAdminEsRechazado() {
        when(usuarioRepository.findByIdentificador("pedro@cacao.com")).thenReturn(Optional.of(agricultor));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.asignarFinca(agronomo.getId(), finca.getId(), "pedro@cacao.com"));
        assertEquals(403, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("Admin desactiva asignación y queda auditado")
    void adminDesactivaAsignacion() {
        UUID asignacionId = UUID.randomUUID();
        AgronomoFinca existing = new AgronomoFinca();
        existing.setId(asignacionId);
        existing.setAgronomo(agronomo);
        existing.setFinca(finca);
        existing.setActiva(true);

        when(usuarioRepository.findByIdentificador("admin@cacao.com")).thenReturn(Optional.of(admin));
        when(agronomoFincaRepository.findById(asignacionId)).thenReturn(Optional.of(existing));
        when(agronomoFincaRepository.save(any(AgronomoFinca.class))).thenAnswer(inv -> inv.getArgument(0));

        AsignacionFincaResponse resp = service.desactivarAsignacion(asignacionId, "admin@cacao.com");

        assertFalse(resp.isActiva());
        assertEquals(admin.getId(), resp.getAsignadoPorId());
    }
}
