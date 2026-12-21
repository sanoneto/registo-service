package com.aneto.registo_horas_service.registoHoras.service;

import com.aneto.registo_horas_service.registoHoras.dto.CommercialSettings;
import com.aneto.registo_horas_service.registoHoras.models.HoursCommercial;
import com.aneto.registo_horas_service.registoHoras.repository.HoursCommercialRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class CommercialService {
    private final HoursCommercialRepository repository;
    private final ObjectMapper mapper;

    public CommercialSettings read(String owner) throws JsonProcessingException {
        var row = repository.findById(owner);
        if (row.isEmpty()) return new CommercialSettings(null, List.of(), List.of());
        var data = mapper.readValue(row.get().getSettings(), CommercialSettings.class);
        return new CommercialSettings(row.get().getRevision(), data.clients(), data.terms());
    }

    @Transactional
    public CommercialSettings save(String owner, CommercialSettings data) throws JsonProcessingException {
        var row = repository.findById(owner).orElseGet(() -> new HoursCommercial(owner, ""));
        if (!Objects.equals(row.getRevision(), data.revision())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        row.update(mapper.writeValueAsString(data));
        var saved = repository.saveAndFlush(row);
        return new CommercialSettings(saved.getRevision(), data.clients(), data.terms());
    }
}
