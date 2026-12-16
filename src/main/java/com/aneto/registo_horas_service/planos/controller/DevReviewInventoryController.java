package com.aneto.registo_horas_service.planos.controller;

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
    private final TrainingExecutionAuthorization authorization;
    private final ExerciseClassificationProposalRepository proposals;
    private final ExerciseCatalogMetadataRepository metadata;
    private final ExerciseMetadataService catalog;
    private final ExerciseVideoReviewService videos;
    private final ExerciseRepository exercises;
    private final PrescriptionOrchestrator engine;
    private final ObjectMapper json;

    record Source(long id, JsonNode proposal, boolean rejected) {}
    record Row(ExerciseMetadataService.Summary exercise,long revision,Object metadata,Source source,
               ExerciseVideoReviewService.Status video) {}
    record ProfileCase(String profile,Context context) {}
    record Coverage(String profile,int eligible,Set<?> gaps,List<String> issues,boolean complete) {}
    record Snapshot(List<Row> rows,List<Coverage> coverage) {}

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
        var status=videos.statuses(exercises.findAll());
        var rows=catalog.list(null,null,false).stream().map(s->{
            var m=entries.get(s.id());
            return new Row(s,m==null?0:m.getRevision(),m==null?null:m.getMetadata(),latest.get(s.id()),status.get(s.id()));
        }).toList();
        var coverage=new ArrayList<Coverage>();
        try(var stream=getClass().getResourceAsStream("/review-dev-profiles.json")){
            for(var test:json.readValue(stream,ProfileCase[].class)){
                var context=test.context();
                var candidates=engine.currentCandidates(context);
                var missing=new TreeSet<>(context.requiredPatterns());
                candidates.values().forEach(c->missing.removeAll(c.metadata().patterns()));
                var result=engine.generate(context);
                coverage.add(new Coverage(test.profile(),candidates.size(),missing,result.issues(),result.plan()!=null && result.issues().isEmpty()));
            }
        }
        return new Snapshot(rows,coverage);
    }
}
