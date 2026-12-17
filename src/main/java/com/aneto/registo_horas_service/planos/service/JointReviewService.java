package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.mapper.ExerciseVideoMapper;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.State;
import com.aneto.registo_horas_service.planos.modelos.ExerciseVideoReview;
import com.aneto.registo_horas_service.planos.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.util.*;
import java.security.*;
import java.io.*;

@org.springframework.stereotype.Service
@Profile("(dev | test) & !prod & !production")
@ConditionalOnProperty(name="training.catalog.dev-batch",havingValue="true")

public class JointReviewService {
    public record Spec(long id,String name,String category,String reference,long proposalId,
                       String role,ExerciseMetadata metadata) {}
    public record Card(Spec spec,Long videoRevision,String version,String blocker) {}
    public record Selection(long id, @NotBlank String version, Long videoRevision) {}
    public record Decision(@NotNull @AssertTrue Boolean confirmed,
                           @NotEmpty @Size(max=7) List<@NotNull @Valid Selection> items) {}
    @org.springframework.beans.factory.annotation.Value("${r2.video-base-url:}")
    private String mediaOrigin="";
    private final TrainingExecutionAuthorization authorization;
    private final ExerciseMetadataService catalog;
    private final ExerciseVideoReviewService videos;
    private final ExerciseRepository exercises;
    private final ExerciseClassificationProposalRepository proposals;
    private final ExerciseClassificationBudgetRepository budget;
    private final Validator validator;
    private final List<Spec> specs;
    private final String version;


    public JointReviewService(TrainingExecutionAuthorization authorization, ExerciseMetadataService catalog,
            ExerciseVideoReviewService videos,ExerciseRepository exercises,ExerciseClassificationProposalRepository proposals,
            ExerciseClassificationBudgetRepository budget,Validator validator,ObjectMapper mapper) throws IOException {
        this.authorization=authorization;
        this.catalog=catalog;
        this.videos=videos;
        this.exercises=exercises;
        this.proposals=proposals;
        this.budget=budget;
        this.validator=validator;

        try(var in=Objects.requireNonNull(getClass().getResourceAsStream("/dev-review-seven.json"))){
            var bytes=in.readAllBytes();
            version=HexFormat.of().formatHex(digest().digest(bytes));
            specs=List.of(mapper.readValue(bytes,Spec[].class));
        }
    }

    private static MessageDigest digest(){
        try{return MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}
    }

    boolean matches(Spec s){
        return !ExerciseVideoMapper.key(s.reference()).isEmpty();
    }

    static boolean compatible(Spec s){
        var m=s.metadata();
        if(m.primaryMuscles().isEmpty() || m.functionalCapacity().isEmpty() || m.experience().isEmpty()
            || m.references().isEmpty() || m.restrictions().isEmpty() || m.planes().isEmpty()
            || m.contractions().isEmpty() || !Collections.disjoint(m.primaryMuscles(),m.secondaryMuscles()))return false;
        return switch(s.category()){
            case "CARDIO" -> m.equipment().contains(ExerciseMetadata.Equipment.ROWER)
                && m.patterns().contains(ExerciseMetadata.Pattern.LOCOMOTION)
                && m.goals().contains(ExerciseMetadata.Goal.ENDURANCE) && m.optPhases().isEmpty();
            case "MOBILIDADE","ALONGAMENTO","ATIVAÇÃO" -> m.patterns().contains(ExerciseMetadata.Pattern.MOBILITY)
                && m.goals().contains(ExerciseMetadata.Goal.MOBILITY) && m.optPhases().isEmpty()
                && m.impact()==ExerciseMetadata.Level.LOW;
            case "OMBROS","BRAÇOS","PERNAS" -> !m.equipment().isEmpty()
                && (m.patterns().contains(ExerciseMetadata.Pattern.ISOLATION)||m.patterns().contains(ExerciseMetadata.Pattern.HINGE))
                && m.goals().contains(ExerciseMetadata.Goal.HYPERTROPHY)
                && m.optPhases().contains(ExerciseMetadata.OptPhase.MUSCULAR_DEVELOPMENT);
            default -> false;
        };
    }

    private Card inspect(Spec s,List<ExerciseMetadataService.Summary> inventory){
        var e=catalog.detail(s.id());
        var v=videos.status(s.id());
        String reference=ExerciseVideoMapper.resolve(e.videoReference(),mediaOrigin);
        var live=new Spec(s.id(),s.name(),s.category(),reference,s.proposalId(),s.role(),s.metadata());
        String revision=HexFormat.of().formatHex(digest().digest((version+"|"+s.id()+"|"+e.videoReference()).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        String error=null;
        if(e.state()!=State.PENDING_REVIEW || e.revision()!=0 || e.metadata()!=null || !e.relations().isEmpty())
            error="Ficha já decidida ou alterada. Consulte o histórico.";
        else if(!s.name().equals(e.name()) || !s.category().equals(e.category())
                || inventory.stream().noneMatch(r->r.id()==s.id() && r.flags().stream().allMatch(f->
                    f.equals("INCOMPLETE_METADATA") || (s.id()==66 && f.equals("SHARED_VIDEO_REFERENCE")))))
            error="Identidade ou referência incompatível.";
        else if(proposals.findFirstByExerciseIdOrderByIdDesc(s.id()).filter(p->p.getId()==s.proposalId()
                && p.getRejectedAt()==null && p.getBaseline().path("id").asLong(-1)==s.id()
                && p.getBaseline().path("revision").asLong(-1)==0
                && s.name().equals(p.getBaseline().path("name").asText())
                && s.category().equals(p.getBaseline().path("category").asText())).isEmpty())
            error="A proposta original mudou.";
        else if(v.blocked() || !matches(live))error="Vídeo bloqueado, alterado ou indisponível.";
        else if(!validator.validate(s.metadata()).isEmpty() || !compatible(s))error="Proposta incompleta.";
        return new Card(live,v.revision(),revision,error);
    }


    @Transactional(readOnly=true)
    public List<Card> queue(Authentication actor){
        authorization.requireSpecialist(actor);
        var inventory=catalog.list(null,null,false);
        return specs.stream().map(s->inspect(s,inventory)).toList();
    }

    private ResponseStatusException conflict(){
        return new ResponseStatusException(HttpStatus.CONFLICT,"Seleção inválida ou desatualizada.");
    }


    @Transactional
    public List<ExerciseMetadataService.Entry> approve(Decision request,Authentication actor){
        authorization.requireSpecialist(actor);
        String reviewer=authorization.requireIdentity(actor);
        if(!Boolean.TRUE.equals(request.confirmed()) || request.items().isEmpty() || request.items().size()>specs.size())throw conflict();
        var selected=new TreeMap<Long,Spec>();
        for(var item:request.items()){
            var spec=specs.stream().filter(s->s.id()==item.id()).findFirst().orElseThrow(this::conflict);
            if(selected.put(item.id(),spec)!=null)throw conflict();
        }
        budget.lockPilot().orElseThrow(this::conflict);
        for(var s:selected.values()){
            exercises.lockForVideoReview(s.id()).orElseThrow(this::conflict);
            proposals.lockById(s.proposalId()).orElseThrow(this::conflict);
        }
        var inventory=catalog.list(null,null,false);
        var result=new ArrayList<ExerciseMetadataService.Entry>();
        UUID batch=UUID.randomUUID();
        for(var item:request.items()){
            var s=selected.get(item.id());
            var card=inspect(s,inventory);
            if(!card.version().equals(item.version()) || card.blocker()!=null || !Objects.equals(card.videoRevision(),item.videoRevision()))throw conflict();
            String note="Lote "+batch+" · origem "+s.proposalId()+" · "+s.role()+" · referência "+card.spec().reference()+" · ficha SHA256 "+card.version();
            var video=videos.record(s.id(),videos.status(s.id()).referenceHash(),item.videoRevision(),
                ExerciseVideoReview.State.CONTENT_VERIFIED,note,reviewer);
            var proposed=catalog.propose(s.id(),0,s.metadata(),Set.of(),ExerciseMetadataService.ProposalSource.MANUAL,
                "Proposta assistida confirmada · "+note,reviewer);
            result.add(catalog.review(s.id(),proposed.revision(),State.VERIFIED,note+" · revisão vídeo "+video.revision(),reviewer));
        }
        return result;
    }
}
