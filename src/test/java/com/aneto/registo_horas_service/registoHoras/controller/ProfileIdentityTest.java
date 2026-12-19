package com.aneto.registo_horas_service.registoHoras.controller;

import com.aneto.registo_horas_service.registoHoras.service.RegistosHorasService;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class ProfileIdentityTest {
    @Test
    void bindsVerifiedPrincipalAndDigestAndRejectsMissingSession() {
        var service = mock(RegistosHorasService.class);
        var id = UUID.fromString("00000000-0000-4000-8000-000000000001");
        var controller = new RegistroHorasController(service);
        when(service.findProfile(any(), any())).thenReturn(List.of());
        var response = controller.getPerfil(id::toString, "Bearer abc");
        assertEquals(403, response.getStatusCode().value());
        verify(service).findProfile(id, "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }
}
