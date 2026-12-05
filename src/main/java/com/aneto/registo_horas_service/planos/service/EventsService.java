package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.PushSubscriptionDTO;
import com.aneto.registo_horas_service.planos.dto.request.EventRequest;
import com.aneto.registo_horas_service.planos.dto.response.EventsResponse;

import java.util.List;
import java.util.UUID;

public interface EventsService {
    EventsResponse create(EventRequest request, String googleToken);
    List<EventsResponse> listAll();
    void agendarAlerta(EventRequest request);
    void enviarNotificacaoPush(PushSubscriptionDTO sub, String titulo, boolean isMobile, String username);
    String confirmarAlerta(UUID id);

    void deleteById(UUID id, String googleToken);
    EventsResponse findById(UUID id);
    EventsResponse update(UUID id, EventRequest request, String googleToken);
    List<EventsResponse> syncFromGoogle(String googleToken, String userId);
}