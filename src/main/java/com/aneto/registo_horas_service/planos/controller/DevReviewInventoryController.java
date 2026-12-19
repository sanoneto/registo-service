package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.mapper.ExerciseVideoMapper;
import com.aneto.registo_horas_service.planos.dto.Prescription.Context;
import com.aneto.registo_horas_service.planos.repository.*;
import com.aneto.registo_horas_service.planos.service.*;
import com.fasterxml.jackson.databind.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@Profile("dev & !prod & !production")
@ConditionalOnProperty(name="training.catalog.dev-batch",havingValue="true")
@RequestMapping("/api/v1/planos/exercicios/admin/dev-batch")
@RequiredArgsConstructor
public class DevReviewInventoryController {
    @org.springframework.beans.factory.annotation.Value("${r2.video-base-url:}")
    private String mediaOrigin="";
    private final TrainingExecutionAuthorization authorization;
    private final ExerciseClassificationProposalRepository proposals;
    private final ExerciseCatalogMetadataRepository metadata;
    private final ExerciseMetadataService catalog;
    private final ExerciseVideoReviewService videos;
    private final ExerciseRepository exercises;
    private final DevProfileCoverage evaluator;
    private final ObjectMapper json;

    record Source(long id, JsonNode proposal, boolean rejected) {}
    record Row(ExerciseMetadataService.Summary exercise,String reference,long revision,Object metadata,Source source,
               ExerciseVideoReviewService.Status video) {}
    record ProfileCase(String profile,Context context) {}
    record Snapshot(List<Row> rows,List<DevProfileCoverage.Coverage> coverage) {}

    @GetMapping("/inventory")
    @Transactional(readOnly=true, isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Snapshot inventory(Authentication actor) throws java.io.IOException {
        authorization.requireSpecialist(actor);
        var latest=new HashMap<Long,Source>();
        for(var p:proposals.findAll()) {
            latest.merge(p.getExerciseId(),new Source(p.getId(),p.getProposal(),p.getRejectedAt()!=null),
                    (a,b)->a.id()>b.id()?a:b);
        }
        var entries=metadata.findAll().stream().collect(java.util.stream.Collectors.toMap(
                m->m.getExerciseId(),m->m));
        var rowsById=exercises.findAll();
        var refs=new HashMap<Long,String>();
        rowsById.forEach(e->refs.put(e.getId(),ExerciseVideoMapper.resolve(e.getVideoUrl(),mediaOrigin)));
        var status=videos.statuses(rowsById);
        var rows=catalog.list(null,null,false).stream().map(s->{
            var m=entries.get(s.id());
            return new Row(s,refs.get(s.id()),m==null?0:m.getRevision(),m==null?null:m.getMetadata(),latest.get(s.id()),status.get(s.id()));
        }).toList();
        var coverage=new ArrayList<DevProfileCoverage.Coverage>();
        try(var stream=getClass().getResourceAsStream("/review-dev-profiles.json")){
            for(var test:json.readValue(stream,ProfileCase[].class)){
                coverage.add(evaluator.measure(test.profile(),test.context()));
            }
        }
        return new Snapshot(rows,coverage);
    }
}
