package com.cacaoscan.backend.service;

import com.cacaoscan.backend.dto.NotificacionResponse;
import com.cacaoscan.backend.exception.ResourceNotFoundException;
import com.cacaoscan.backend.model.*;
import com.cacaoscan.backend.repository.NotificacionRepository;
import com.cacaoscan.backend.repository.UsuarioRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

/**
 * Bandeja de notificaciones en la app. Las notificaciones se crean dentro de la
 * misma transacción que el evento que las origina (visita, diagnóstico), de modo
 * que no quedan avisos de operaciones que fallaron.
 */
@Service
public class NotificacionService {

    private static final int MAX_TITULO = 150;
    private static final int MAX_MENSAJE = 500;
    private static final DateTimeFormatter FECHA_VISITA =
            DateTimeFormatter.ofPattern("EEEE d 'de' MMMM 'a las' h:mm a", Locale.forLanguageTag("es-CO"));

    private final NotificacionRepository notificacionRepository;
    private final UsuarioRepository usuarioRepository;

    public NotificacionService(NotificacionRepository notificacionRepository,
                               UsuarioRepository usuarioRepository) {
        this.notificacionRepository = notificacionRepository;
        this.usuarioRepository = usuarioRepository;
    }

    // ======================== Creación ========================

    /**
     * Crea una notificación si el destinatario existe y tiene las notificaciones activas.
     *
     * @return la notificación guardada, o {@code null} si no se creó
     */
    @Transactional
    public Notificacion crear(Usuario destinatario, TipoNotificacion tipo, String titulo,
                              String mensaje, UUID referenciaId) {
        if (destinatario == null || !destinatario.isNotificacionesActivas()) {
            return null;
        }
        Notificacion n = new Notificacion();
        n.setUsuario(destinatario);
        n.setTipo(tipo);
        n.setTitulo(truncar(titulo, MAX_TITULO));
        n.setMensaje(truncar(mensaje, MAX_MENSAJE));
        n.setReferenciaId(referenciaId);
        return notificacionRepository.save(n);
    }

    public void notificarVisitaProgramada(VisitaTecnica v) {
        crear(v.getAgricultor(), TipoNotificacion.VISITA_PROGRAMADA,
                "Visita técnica programada",
                v.getAgronomo().getNombre() + " visitará " + v.getFinca().getNombre()
                        + " el " + fechaFinDeFrase(v.getFechaProgramada()) + motivo(v),
                v.getId());
    }

    public void notificarVisitaReprogramada(VisitaTecnica v) {
        crear(v.getAgricultor(), TipoNotificacion.VISITA_REPROGRAMADA,
                "Visita técnica reprogramada",
                "La visita a " + v.getFinca().getNombre() + " cambió al "
                        + fechaFinDeFrase(v.getFechaProgramada()),
                v.getId());
    }

    public void notificarVisitaCancelada(VisitaTecnica v) {
        String razon = v.getMotivoCancelacion() != null && !v.getMotivoCancelacion().isBlank()
                ? " Motivo: " + v.getMotivoCancelacion().trim() : "";
        crear(v.getAgricultor(), TipoNotificacion.VISITA_CANCELADA,
                "Visita técnica cancelada",
                "Se canceló la visita a " + v.getFinca().getNombre() + " del "
                        + fechaFinDeFrase(v.getFechaProgramada()) + razon,
                v.getId());
    }

    public void notificarVisitaCompletada(VisitaTecnica v) {
        boolean conRecomendaciones = v.getRecomendaciones() != null && !v.getRecomendaciones().isBlank();
        crear(v.getAgricultor(), TipoNotificacion.VISITA_COMPLETADA,
                "Visita técnica finalizada",
                v.getAgronomo().getNombre() + " finalizó la visita a " + v.getFinca().getNombre() + "."
                        + (conRecomendaciones ? " Ya puedes consultar sus recomendaciones en el historial de visitas." : ""),
                v.getId());
    }

    public void notificarDiagnosticoAlerta(Usuario agronomo, Diagnostico d) {
        Usuario agricultor = d.getUsuario();
        String finca = agricultor.getNombreFinca() != null && !agricultor.getNombreFinca().isBlank()
                ? agricultor.getNombreFinca() : "la finca de " + agricultor.getNombre();
        String severidad = d.getSeveridad() != null ? " (severidad " + d.getSeveridad().toLowerCase(Locale.ROOT) + ")" : "";
        crear(agronomo, TipoNotificacion.DIAGNOSTICO_ALERTA,
                "Alerta fitosanitaria",
                agricultor.getNombre() + " registró " + d.getNombreEnfermedad() + severidad + " en " + finca + ".",
                d.getId());
    }

    // ======================== Bandeja ========================

    @Transactional(readOnly = true)
    public Page<NotificacionResponse> listar(String identificador, Pageable pageable) {
        Usuario usuario = obtenerUsuario(identificador);
        return notificacionRepository.findByUsuarioOrderByCreatedAtDesc(usuario, pageable)
                .map(NotificacionService::toResponse);
    }

    @Transactional(readOnly = true)
    public long contarNoLeidas(String identificador) {
        return notificacionRepository.countByUsuarioAndLeidaFalse(obtenerUsuario(identificador));
    }

    @Transactional
    public NotificacionResponse marcarLeida(UUID id, String identificador) {
        Usuario usuario = obtenerUsuario(identificador);
        Notificacion n = notificacionRepository.findByIdAndUsuario(id, usuario)
                .orElseThrow(() -> new ResourceNotFoundException("Notificación no encontrada"));
        if (!n.isLeida()) {
            n.setLeida(true);
            n = notificacionRepository.save(n);
        }
        return toResponse(n);
    }

    @Transactional
    public int marcarTodasLeidas(String identificador) {
        return notificacionRepository.marcarTodasLeidas(obtenerUsuario(identificador));
    }

    // ======================== Helpers ========================

    private Usuario obtenerUsuario(String identificador) {
        return usuarioRepository.findByIdentificador(identificador)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
    }

    /** Fecha seguida del punto final, sin duplicarlo cuando la hora ya termina en "a. m." / "p. m.". */
    static String fechaFinDeFrase(LocalDateTime fecha) {
        String texto = formatearFecha(fecha);
        return texto.endsWith(".") ? texto : texto + ".";
    }

    static String formatearFecha(LocalDateTime fecha) {
        return fecha == null ? "" : FECHA_VISITA.format(fecha);
    }

    private static String motivo(VisitaTecnica v) {
        return v.getMotivo() != null && !v.getMotivo().isBlank() ? " Motivo: " + v.getMotivo().trim() : "";
    }

    private static String truncar(String texto, int max) {
        if (texto == null) return "";
        return texto.length() <= max ? texto : texto.substring(0, max - 1) + "…";
    }

    private static NotificacionResponse toResponse(Notificacion n) {
        return new NotificacionResponse(n.getId(), n.getTipo().name(), n.getTitulo(), n.getMensaje(),
                n.getReferenciaId(), n.isLeida(), n.getCreatedAt());
    }
}
