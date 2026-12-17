package com.cacaoscan.backend.service;

import com.cacaoscan.backend.exception.ResourceNotFoundException;
import com.cacaoscan.backend.model.*;
import com.cacaoscan.backend.repository.NotificacionRepository;
import com.cacaoscan.backend.repository.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class NotificacionServiceTest {

    private NotificacionRepository notificacionRepository;
    private UsuarioRepository usuarioRepository;
    private NotificacionService service;

    private Usuario agricultor;
    private Usuario agronomo;
    private VisitaTecnica visita;

    @BeforeEach
    void setUp() {
        notificacionRepository = mock(NotificacionRepository.class);
        usuarioRepository = mock(UsuarioRepository.class);
        service = new NotificacionService(notificacionRepository, usuarioRepository);
        when(notificacionRepository.save(any(Notificacion.class))).thenAnswer(inv -> inv.getArgument(0));

        agricultor = new Usuario();
        agricultor.setId(UUID.randomUUID());
        agricultor.setNombre("Juan Pérez");
        agricultor.setRol(Rol.AGRICULTOR);

        agronomo = new Usuario();
        agronomo.setId(UUID.randomUUID());
        agronomo.setNombre("Ing. Carlos Gómez");
        agronomo.setRol(Rol.EXPERTO);

        Finca finca = new Finca();
        finca.setNombre("La Esmeralda");

        visita = new VisitaTecnica();
        visita.setId(UUID.randomUUID());
        visita.setAgricultor(agricultor);
        visita.setAgronomo(agronomo);
        visita.setFinca(finca);
        visita.setFechaProgramada(LocalDateTime.of(2026, 12, 20, 9, 0));
        visita.setMotivo("Control de moniliasis");
    }

    @Test
    @DisplayName("Visita programada: notifica al agricultor con agrónomo, finca, fecha y motivo")
    void notificaVisitaProgramada() {
        service.notificarVisitaProgramada(visita);

        ArgumentCaptor<Notificacion> captor = ArgumentCaptor.forClass(Notificacion.class);
        verify(notificacionRepository).save(captor.capture());
        Notificacion n = captor.getValue();
        assertSame(agricultor, n.getUsuario());
        assertEquals(TipoNotificacion.VISITA_PROGRAMADA, n.getTipo());
        assertEquals(visita.getId(), n.getReferenciaId());
        assertFalse(n.isLeida());
        assertTrue(n.getMensaje().contains("Ing. Carlos Gómez"));
        assertTrue(n.getMensaje().contains("La Esmeralda"));
        assertTrue(n.getMensaje().contains("20 de diciembre"), n.getMensaje());
        assertTrue(n.getMensaje().contains("Control de moniliasis"));
    }

    @Test
    @DisplayName("No crea notificaciones si el usuario las desactivó")
    void respetaPreferencia() {
        agricultor.setNotificacionesActivas(false);

        assertNull(service.crear(agricultor, TipoNotificacion.VISITA_CANCELADA, "t", "m", null));
        service.notificarVisitaCancelada(visita);

        verify(notificacionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Trunca mensajes que exceden la longitud de la columna")
    void truncaMensajesLargos() {
        Notificacion n = service.crear(agricultor, TipoNotificacion.VISITA_COMPLETADA,
                "Título", "x".repeat(800), null);

        assertEquals(500, n.getMensaje().length());
        assertTrue(n.getMensaje().endsWith("…"));
    }

    @Test
    @DisplayName("Marcar como leída solo encuentra notificaciones del propio usuario")
    void marcarLeidaAjena() {
        UUID id = UUID.randomUUID();
        when(usuarioRepository.findByIdentificador("agricultor@cacao.com")).thenReturn(Optional.of(agricultor));
        when(notificacionRepository.findByIdAndUsuario(id, agricultor)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> service.marcarLeida(id, "agricultor@cacao.com"));
    }

    @Test
    @DisplayName("Marcar como leída cambia el estado y persiste")
    void marcarLeida() {
        Notificacion n = new Notificacion();
        n.setId(UUID.randomUUID());
        n.setUsuario(agricultor);
        n.setTipo(TipoNotificacion.VISITA_PROGRAMADA);
        n.setTitulo("t");
        n.setMensaje("m");
        when(usuarioRepository.findByIdentificador("agricultor@cacao.com")).thenReturn(Optional.of(agricultor));
        when(notificacionRepository.findByIdAndUsuario(n.getId(), agricultor)).thenReturn(Optional.of(n));

        assertTrue(service.marcarLeida(n.getId(), "agricultor@cacao.com").leida());
        verify(notificacionRepository).save(n);
    }

    @Test
    @DisplayName("Criterio de alerta de diagnóstico coincide con el contador de alertas activas")
    void criterioAlertaDiagnostico() {
        Diagnostico sano = new Diagnostico();
        sano.setTieneEnfermedad(false);
        sano.setCodigoClase("monilia_m3");
        assertFalse(DiagnosticoService.esAlerta(sano));

        Diagnostico m1 = new Diagnostico();
        m1.setTieneEnfermedad(true);
        m1.setCodigoClase("monilia_m1");
        m1.setSeveridad("Baja");
        assertFalse(DiagnosticoService.esAlerta(m1));

        Diagnostico m2 = new Diagnostico();
        m2.setTieneEnfermedad(true);
        m2.setCodigoClase("monilia_m2");
        assertTrue(DiagnosticoService.esAlerta(m2));

        Diagnostico severa = new Diagnostico();
        severa.setTieneEnfermedad(true);
        severa.setCodigoClase("otra");
        severa.setSeveridad("Alta");
        assertTrue(DiagnosticoService.esAlerta(severa));
    }

    @Test
    @DisplayName("La fecha de la visita cierra la frase con un solo punto")
    void fechaSinPuntoDoble() {
        String manana = NotificacionService.fechaFinDeFrase(LocalDateTime.of(2026, 12, 20, 9, 0));
        String tarde = NotificacionService.fechaFinDeFrase(LocalDateTime.of(2026, 12, 20, 15, 30));
        assertFalse(manana.endsWith(".."), manana);
        assertFalse(tarde.endsWith(".."), tarde);
        assertTrue(manana.endsWith("."), manana);
        assertTrue(tarde.endsWith("."), tarde);
        assertEquals("", NotificacionService.formatearFecha(null));
    }
}
