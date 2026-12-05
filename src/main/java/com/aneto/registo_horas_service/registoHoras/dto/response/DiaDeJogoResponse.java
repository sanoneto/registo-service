package com.aneto.registo_horas_service.registoHoras.dto.response;

import java.util.List;

public record DiaDeJogoResponse(
         String data,
         List<JogosResponse> jogos
) {
}
