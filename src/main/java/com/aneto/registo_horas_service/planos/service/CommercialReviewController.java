package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.mapper.ExerciseVideoMapper;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.State;
import com.aneto.registo_horas_service.planos.modelos.ExerciseVideoReview;
import com.aneto.registo_horas_service.planos.repository.ExerciseRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.io.IOException;
import java.util.*;

@RestController
@Profile("(prod | production) & !dev & !test")
@RequestMapping("/api/v1/planos/exercicios/revisao-conjunta")
public class CommercialReviewController {
    public record Evidence(long id,String name,String category,String subcategory,String reference,
                           ExerciseMetadata metadata,long revision,long source,String evidence) {}
    public record Card(Evidence proposal,String url,Long videoRevision,String blocker) {}
    public record Item(long id,@NotBlank String evidence,Long videoRevision) {}
    public record Decision(@NotNull @AssertTrue Boolean confirmed,
                           @NotEmpty @Size(max=20) List<@NotNull @Valid Item> items) {}
    private final TrainingExecutionAuthorization auth;
    private final ExerciseMetadataService catalog;
    private final ExerciseVideoReviewService videos;
    private final ExerciseRepository exercises;
    private final Validator validator;
    private final String origin;
    private final Map<Long,Evidence> sources=new TreeMap<>();

    public CommercialReviewController(TrainingExecutionAuthorization auth,ExerciseMetadataService catalog,
            ExerciseVideoReviewService videos,ExerciseRepository exercises,Validator validator,
            @Value("${r2.video-base-url:}") String origin,ObjectMapper json) throws IOException {
        this.auth=auth;this.catalog=catalog;this.videos=videos;this.exercises=exercises;
        this.validator=validator;this.origin=origin;
        try(var stream=getClass().getResourceAsStream("/catalog-evidence-v1.json")){
            for(var e:json.readValue(stream,Evidence[].class)){
                if(sources.put(e.id(),e)!=null || !e.evidence().matches("[a-f0-9]{64}"))
                    throw new IOException("Origem repetida ou inválida");
            }
        }
        if(!sources.keySet().equals(CommercialPrescriptionConfiguration.RELEASE_IDS))
            throw new IOException("Lote de revisão incompleto");
    }

    private String reviewer(Authentication actor){
        auth.requireSpecialist(actor);
        String id=auth.requireIdentity(actor);
        if(!CommercialPrescriptionConfiguration.validSubject(id))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return id;
    }

    private Card card(Evidence s){
        var e=catalog.detail(s.id());
        var v=videos.status(s.id());
        String url=ExerciseVideoMapper.resolve(e.videoReference(),origin);
        String blocked=null;
        if(e.state()!=State.PENDING_REVIEW || e.revision()!=0 || e.metadata()!=null || !e.relations().isEmpty())
            blocked="Ficha já decidida ou alterada";
        else if(!s.name().equals(e.name()) || !Objects.equals(s.category(),e.category())
                || !Objects.equals(s.subcategory(),e.subcategory())) blocked="Identidade divergente";
        else if(v.blocked() || url.isBlank() || !url.equals(ExerciseVideoMapper.resolve(s.reference(),origin)))
            blocked="Demonstração incompatível";
        else if(!validator.validate(s.metadata()).isEmpty() || s.metadata().references().isEmpty())
            blocked="Metadados incompletos";
        return new Card(s,url,v.revision(),blocked);
    }

    @GetMapping @Transactional(readOnly=true)
    public List<Card> queue(Authentication actor){
        reviewer(actor);
        return sources.values().stream().map(this::card).toList();
    }

    private ResponseStatusException conflict(){
        return new ResponseStatusException(HttpStatus.CONFLICT,"Seleção inválida ou desatualizada.");
    }

    @PostMapping @Transactional
    public List<ExerciseMetadataService.Entry> approve(@Valid @RequestBody Decision request,Authentication actor){
        String reviewer=reviewer(actor);
        if(!Boolean.TRUE.equals(request.confirmed()) || request.items().isEmpty())throw conflict();
        var selected=new TreeMap<Long,Item>();
        for(var item:request.items()){
            var spec=sources.get(item.id());
            if(spec==null || !spec.evidence().equals(item.evidence()) || selected.put(item.id(),item)!=null)
                throw conflict();
        }
        var batch=UUID.randomUUID();
        var results=new ArrayList<ExerciseMetadataService.Entry>();
        for(var item:selected.values()){
            long id=item.id();
            var e=exercises.lockForVideoReview(id).orElseThrow(this::conflict);
            var spec=sources.get(id);
            var live=card(spec);
            if(e.isArchived() || live.blocker()!=null || !Objects.equals(item.videoRevision(),live.videoRevision()))
                throw conflict();
            String note="Lote "+batch+" · origem DEV #"+spec.source()+" rev "+spec.revision()+" SHA256 "+spec.evidence();
            var video=videos.record(id,videos.status(id).referenceHash(),item.videoRevision(),
                    ExerciseVideoReview.State.CONTENT_VERIFIED,note,reviewer);
            results.add(catalog.confirmEvidence(id,spec.metadata(),note+" · vídeo "+video.revision(),reviewer));
        }
        return results;
    }
}
