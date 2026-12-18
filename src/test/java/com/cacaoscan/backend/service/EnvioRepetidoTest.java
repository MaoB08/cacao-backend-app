package com.cacaoscan.backend.service;

import com.cacaoscan.backend.dto.DiagnosticoDTOs.DiagnosticoResponse;
import com.cacaoscan.backend.dto.LoteDTOs.CrearLoteRequest;
import com.cacaoscan.backend.dto.VentaCacaoRequest;
import com.cacaoscan.backend.model.*;
import com.cacaoscan.backend.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** El teléfono repite un envío cuya respuesta se perdió: no debe crear un segundo registro. */
class EnvioRepetidoTest {

    private static final String EMAIL = "juan@test.com";

    private final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    private final UUID clave = UUID.randomUUID();
    private final Usuario usuario = new Usuario();

    @BeforeEach
    void setUp() {
        usuario.setId(UUID.randomUUID());
        when(usuarios.findByIdentificador(EMAIL)).thenReturn(Optional.of(usuario));
    }

    @Test
    void venta() {
        VentaCacaoRepository ventas = mock(VentaCacaoRepository.class);
        VentaCacao existente = new VentaCacao();
        existente.setId(UUID.randomUUID());
        when(ventas.findByUsuarioIdAndClaveCliente(usuario.getId(), clave)).thenReturn(Optional.of(existente));
        VentaCacaoRequest request = new VentaCacaoRequest();
        request.setClaveCliente(clave);

        assertEquals(existente.getId(), new VentaCacaoService(ventas, usuarios).registrarVenta(EMAIL, request).getId());
        verify(ventas, never()).save(any());
    }

    @Test
    void lote() {
        LoteRepository lotes = mock(LoteRepository.class);
        FincaRepository fincas = mock(FincaRepository.class);
        Finca finca = new Finca();
        finca.setId(UUID.randomUUID());
        finca.setUsuario(usuario);
        Lote existente = new Lote();
        existente.setId(UUID.randomUUID());
        existente.setFinca(finca);
        when(fincas.bloquear(finca.getId())).thenReturn(Optional.of(finca));
        when(lotes.findByFincaAndClaveCliente(finca, clave)).thenReturn(Optional.of(existente));
        // El nombre ya existe porque lo creó el primer envío: no debe dar error
        when(lotes.existsByFincaAndNombreIgnoreCase(any(), any())).thenReturn(true);
        CrearLoteRequest request = new CrearLoteRequest();
        request.setFincaId(finca.getId());
        request.setClaveCliente(clave);

        LoteService service = new LoteService(lotes, fincas, usuarios,
                mock(InspeccionRepository.class), mock(DeteccionGeoreferenciadaRepository.class));
        assertEquals(existente.getId(), service.crearLote(request, EMAIL).getId());
        verify(lotes, never()).save(any());
    }

    @Test
    void diagnostico() {
        DiagnosticoRepository diagnosticos = mock(DiagnosticoRepository.class);
        Diagnostico existente = new Diagnostico();
        existente.setId(UUID.randomUUID());
        when(diagnosticos.findByUsuarioIdAndClaveCliente(usuario.getId(), clave)).thenReturn(Optional.of(existente));
        DiagnosticoResponse dto = new DiagnosticoResponse();
        dto.setClaveCliente(clave);

        DiagnosticoService service = new DiagnosticoService(diagnosticos, usuarios, new ObjectMapper(), mock(MlServiceClient.class));
        assertEquals(existente.getId(), service.guardarDiagnostico(dto, EMAIL).getId());
        verify(diagnosticos, never()).save(any());
    }
}
