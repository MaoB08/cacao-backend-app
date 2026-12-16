package com.cacaoscan.backend.service;

import com.cacaoscan.backend.dto.DeteccionGeoreferenciadaDTOs.CrearDeteccionRequest;
import com.cacaoscan.backend.model.Finca;
import com.cacaoscan.backend.model.Inspeccion;
import com.cacaoscan.backend.model.Lote;
import com.cacaoscan.backend.model.Usuario;
import com.cacaoscan.backend.repository.*;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Point;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class DeteccionOwnershipTest {

    @Test
    void rechazaVincularDeteccionAInspeccionAjenaYConsultaLotesPorUsuario() {
        DeteccionGeoreferenciadaRepository deteccionRepo = mock(DeteccionGeoreferenciadaRepository.class);
        LoteRepository loteRepo = mock(LoteRepository.class);
        InspeccionRepository inspeccionRepo = mock(InspeccionRepository.class);
        UsuarioRepository usuarioRepo = mock(UsuarioRepository.class);

        DeteccionGeoreferenciadaService service = new DeteccionGeoreferenciadaService(
                deteccionRepo, loteRepo, inspeccionRepo, usuarioRepo);

        Usuario atacante = new Usuario();
        atacante.setId(UUID.randomUUID());
        Usuario dueno = new Usuario();
        dueno.setId(UUID.randomUUID());

        Finca fincaDueno = new Finca();
        fincaDueno.setUsuario(dueno);
        Lote loteDueno = new Lote();
        loteDueno.setFinca(fincaDueno);
        Inspeccion inspeccionAjena = new Inspeccion();
        UUID inspeccionId = UUID.randomUUID();
        inspeccionAjena.setId(inspeccionId);
        inspeccionAjena.setLote(loteDueno);

        when(usuarioRepo.findByIdentificador("atacante@cacao.com")).thenReturn(Optional.of(atacante));
        when(loteRepo.findByContainingPointAndUsuarioId(any(Point.class), eq(atacante.getId())))
                .thenReturn(Optional.empty());
        when(inspeccionRepo.findById(inspeccionId)).thenReturn(Optional.of(inspeccionAjena));

        CrearDeteccionRequest req = new CrearDeteccionRequest();
        req.setLatitud(6.88);
        req.setLongitud(-73.41);
        req.setEnfermedad("Moniliasis");
        req.setPorcentajeConfianza(new java.math.BigDecimal("85.0"));
        req.setInspeccionId(inspeccionId);

        assertThrows(IllegalArgumentException.class,
                () -> service.crearDeteccion(req, "atacante@cacao.com"));

        verify(loteRepo).findByContainingPointAndUsuarioId(any(Point.class), eq(atacante.getId()));
        verify(loteRepo, never()).findByContainingPoint(any());
        verify(inspeccionRepo, never()).save(any());
    }
}
