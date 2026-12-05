package com.aneto.registo_horas_service.registoHoras.service;

import com.aneto.registo_horas_service.registoHoras.dto.response.SessaoCinemaDTO;
import org.jsoup.nodes.Element;

import java.util.List;

public interface CinemaSessoesService {
    List<SessaoCinemaDTO> buscarSessoesPorFilme(String titulo, String cidade);

    String extrairTextoLimpo(Element parent, String cssQuery);
    String extrairCidade(String nomeCinema);
    String toSlug(String input);
}
