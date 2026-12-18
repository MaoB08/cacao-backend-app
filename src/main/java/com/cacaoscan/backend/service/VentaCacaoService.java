package com.cacaoscan.backend.service;

import com.cacaoscan.backend.dto.VentaCacaoRequest;
import com.cacaoscan.backend.dto.VentaCacaoResponse;
import com.cacaoscan.backend.exception.ResourceNotFoundException;
import com.cacaoscan.backend.model.Usuario;
import com.cacaoscan.backend.model.VentaCacao;
import com.cacaoscan.backend.repository.UsuarioRepository;
import com.cacaoscan.backend.repository.VentaCacaoRepository;
import com.cacaoscan.backend.util.MomentoCliente;
import com.cacaoscan.backend.util.Paginacion;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.format.DateTimeFormatter;
import java.util.UUID;

@Service
public class VentaCacaoService {

    private final VentaCacaoRepository ventaCacaoRepository;
    private final UsuarioRepository usuarioRepository;

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    public VentaCacaoService(VentaCacaoRepository ventaCacaoRepository, UsuarioRepository usuarioRepository) {
        this.ventaCacaoRepository = ventaCacaoRepository;
        this.usuarioRepository = usuarioRepository;
    }

    @Transactional
    public VentaCacaoResponse registrarVenta(String email, VentaCacaoRequest request) {
        Usuario usuario = usuarioRepository.findByIdentificador(email)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado"));

        if (request.getClaveCliente() != null) {
            var repetida = ventaCacaoRepository.findByUsuarioIdAndClaveCliente(usuario.getId(), request.getClaveCliente());
            if (repetida.isPresent()) return mapToResponse(repetida.get());
        }

        VentaCacao venta = new VentaCacao();
        venta.setClaveCliente(request.getClaveCliente());
        venta.setFecha(MomentoCliente.oAhora(request.getRegistradaEn()));
        venta.setUsuario(usuario);
        venta.setCantidad(request.getCantidad());
        venta.setUnidad(request.getUnidad());
        venta.setTipoGrano(request.getTipoGrano());
        venta.setHumedad(request.getHumedad());
        venta.setTotalEstimado(request.getTotalEstimado());

        VentaCacao guardada = ventaCacaoRepository.save(venta);
        return mapToResponse(guardada);
    }

    @Transactional(readOnly = true)
    public Page<VentaCacaoResponse> obtenerVentasUsuario(String email, int page, int size) {
        Usuario usuario = usuarioRepository.findByIdentificador(email)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado"));

        // El id desempata para que las páginas no repitan ni salten filas
        return ventaCacaoRepository.findByUsuarioId(usuario.getId(),
                        Paginacion.de(page, size, Sort.by(Sort.Direction.DESC, "fecha", "id")))
                .map(this::mapToResponse);
    }

    @Transactional
    public void eliminarVenta(String email, UUID ventaId) {
        Usuario usuario = usuarioRepository.findByIdentificador(email)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado"));

        VentaCacao venta = ventaCacaoRepository.findByIdAndUsuarioId(ventaId, usuario.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Registro de venta no encontrado"));

        ventaCacaoRepository.delete(venta);
    }

    @Transactional
    public void eliminarTodasVentas(String email) {
        Usuario usuario = usuarioRepository.findByIdentificador(email)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado"));

        ventaCacaoRepository.deleteByUsuarioId(usuario.getId());
    }

    private VentaCacaoResponse mapToResponse(VentaCacao venta) {
        String fechaFormateada = venta.getFecha() != null
                ? venta.getFecha().format(DATE_FORMATTER)
                : "";

        return new VentaCacaoResponse(
                venta.getId(),
                venta.getCantidad(),
                venta.getUnidad(),
                venta.getTipoGrano(),
                venta.getHumedad(),
                venta.getTotalEstimado(),
                fechaFormateada
        );
    }
}
