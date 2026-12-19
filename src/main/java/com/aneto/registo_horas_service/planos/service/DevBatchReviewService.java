package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.mapper.ExerciseVideoMapper;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata;
import com.aneto.registo_horas_service.planos.modelos.ExerciseCatalogMetadata.State;
import com.aneto.registo_horas_service.planos.modelos.ExerciseVideoReview;
import com.aneto.registo_horas_service.planos.repository.*;
import com.aneto.registo_horas_service.planos.service.ExerciseMetadataService.Entry;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import static com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Pattern.*;

@Service
@Profile("(dev | test) & !prod & !production")
@ConditionalOnProperty(name="training.catalog.dev-batch",havingValue="true")
@RequiredArgsConstructor
public class DevBatchReviewService {
    private final TrainingExecutionAuthorization authorization;
    private final ExerciseMetadataService catalog;
    private final ExerciseVideoReviewService videos;
    private final ExerciseRepository exercises;
    private final ExerciseClassificationProposalRepository proposals;
    private final ExerciseClassificationBudgetRepository budget;
    private final Validator validator;

    // Lista fechada da triagem DEV 3. Qualquer outra versão volta à revisão individual.
    record Evidence(long proposal, ExerciseMetadata.Pattern pattern, String restriction) {}
    static final Map<Long,Evidence> POLICY=Map.of(
        37L,new Evidence(67,HORIZONTAL_PUSH,null),
        48L,new Evidence(69,VERTICAL_PULL,null),
        57L,new Evidence(72,VERTICAL_PUSH,"PAIN_WITH_OVERHEAD_LOAD"),
        65L,new Evidence(73,ANTI_EXTENSION,null),
        79L,new Evidence(75,SQUAT,"PAIN_DURING_SQUAT"));

    public record Item(@NotNull Long id, @NotNull @PositiveOrZero Long revision,
                       @NotNull @Positive Long videoRevision, @NotNull @Positive Long proposalId,
                       @NotNull @AssertTrue Boolean variantConfirmed) {}
    public record Decision(@NotNull @AssertTrue Boolean confirmed, @NotBlank @Size(max=300) String reason,
                           @NotEmpty @Size(max=5) List<@NotNull @Valid Item> items) {}
    public record Card(Entry entry, Long videoRevision, long proposalId, List<String> blockers) {}

    @Transactional(readOnly=true)
    public List<Card> queue(Authentication actor) {
        authorization.requireSpecialist(actor);
        var inventory=catalog.list(null,null,false);
        return inventory.stream().filter(r -> r.state()==State.PROPOSED)
                .map(ExerciseMetadataService.Summary::id).sorted().map(id->inspect(id,inventory)).toList();
    }

    private Card inspect(long id,List<ExerciseMetadataService.Summary> inventory) {
        var policy=POLICY.get(id);
        var entry=catalog.detail(id);
        var status=videos.status(id);
        var errors=new ArrayList<String>();
        if(ExerciseVideoMapper.key(entry.videoReference()).isEmpty() || status.blocked()
                || status.state()!=ExerciseVideoReview.State.CONTENT_VERIFIED || status.revision()==null)
            errors.add("Confirmar o conteúdo do vídeo original");
        if(inventory.stream().noneMatch(r->r.id()==id && r.flags().stream().allMatch("INCOMPLETE_METADATA"::equals)))
            errors.add("Resolver alertas do inventário individualmente");
        var proposal=proposals.findFirstByExerciseIdOrderByIdDesc(id);
        if(proposal.filter(p->(policy==null || p.getId()==policy.proposal()) && p.getRejectedAt()==null
                && entry.name().equals(p.getBaseline().path("name").asText())).isEmpty())
            errors.add("Proposta de origem alterada ou rejeitada");
        if(entry.state()!=State.PROPOSED) errors.add(entry.state()==State.PENDING_REVIEW?
                "Completar e guardar a proposta":"Decisão já registada");
        var m=entry.metadata();
        if(m==null || !validator.validate(m).isEmpty() || m.primaryMuscles().isEmpty()
                || m.patterns().isEmpty() || (policy!=null && !m.patterns().contains(policy.pattern())) || m.planes().isEmpty() || m.contractions().isEmpty()
                || m.references().isEmpty() || m.experience().isEmpty() || m.functionalCapacity().isEmpty()
                || m.goals().isEmpty() || (m.optPhases().isEmpty() && !Set.of("CARDIO","MOBILIDADE","ATIVAÇÃO","ALONGAMENTO").contains(Objects.toString(entry.category(),""))) || (m.equipment().isEmpty() && !"ALONGAMENTO".equals(entry.category()))
                || !Collections.disjoint(m.primaryMuscles(),m.secondaryMuscles()))
            errors.add("Completar os metadados, equipamento, capacidade e fontes ou rever individualmente");
        else if(policy!=null && policy.restriction()!=null && m.restrictions().stream().noneMatch(r->
                policy.restriction().equals(r.conditionCode()) && r.action()!=null))
            errors.add("Rever a restrição de segurança da proposta original");
        boolean preparation=entry.category()!=null && Set.of("CARDIO","MOBILIDADE","ATIVAÇÃO","ALONGAMENTO").contains(entry.category());
        if(policy==null && (id==328L || entry.category()==null || (!preparation && !Set.of("PEITO","PERNAS","COSTAS","OMBROS","BRAÇOS","CORE").contains(entry.category()))
                || m==null || m.restrictions()==null || !m.restrictions().isEmpty()
                || (preparation && (!m.optPhases().isEmpty() || ("CARDIO".equals(entry.category()) ? !m.patterns().contains(LOCOMOTION) || !m.goals().contains(ExerciseMetadata.Goal.ENDURANCE) : !m.patterns().contains(MOBILITY) || !m.goals().contains(ExerciseMetadata.Goal.MOBILITY))))
                || m.optPhases()==null || m.optPhases().contains(ExerciseMetadata.OptPhase.POWER)
                || proposal.filter(p->p.getBaseline().path("id").asLong(-1)==id
                    && p.getBaseline().path("revision").asLong(-1)<entry.revision()
                    && p.getBaseline().path("category").asText().equals(entry.category())).isEmpty()))
            errors.add("Exige revisão individual da segurança e da origem");
        return new Card(entry,status.revision(),proposal.map(p->p.getId()).orElse(0L),List.copyOf(errors));
    }

    private ResponseStatusException conflict(){
        return new ResponseStatusException(HttpStatus.CONFLICT,"Lote não aprovado. Recarregue a fila e confirme as versões e os alertas.");
    }

    @Transactional
    public List<Entry> approve(Decision request, Authentication actor) {
        authorization.requireSpecialist(actor);
        String reviewer=authorization.requireIdentity(actor);
        if(!validator.validate(request).isEmpty() || !Boolean.TRUE.equals(request.confirmed())
                || request.items().isEmpty() || request.items().size()>POLICY.size()) throw conflict();
        var ids=new TreeSet<Long>();
        for(var item:request.items()){
            var policy=POLICY.get(item.id());
            if(policy==null && (item.id()==328L || proposals.findFirstByExerciseIdOrderByIdDesc(item.id())
                    .filter(p->p.getId().equals(item.proposalId()) && p.getRejectedAt()==null).isEmpty())) throw conflict();
            if(!ids.add(item.id()) || (policy!=null && policy.proposal()!=item.proposalId())
                    || !Boolean.TRUE.equals(item.variantConfirmed()))throw conflict();
        }
        budget.lockPilot().orElseThrow(this::conflict);
        for(long id:ids){
            exercises.lockForVideoReview(id).orElseThrow(this::conflict);
            var source=request.items().stream().filter(i->i.id()==id).findFirst().orElseThrow(this::conflict);
            proposals.lockById(source.proposalId()).orElseThrow(this::conflict);
        }
        var inventory=catalog.list(null,null,false);
        for(var item:request.items()){
            var card=inspect(item.id(),inventory);
            if(card.proposalId()!=item.proposalId() || !card.blockers().isEmpty() || card.entry().revision()!=item.revision()
                    || !Objects.equals(card.videoRevision(),item.videoRevision()))throw conflict();
        }
        UUID batch=UUID.randomUUID();
        var saved=new ArrayList<Entry>();
        for(var item:request.items()){
            String note="Lote DEV "+batch+" · fonte "+item.proposalId()+" · vídeo "+item.videoRevision()
                    +" · variante, equipamento e restrições confirmados · "+request.reason().strip();
            saved.add(catalog.review(item.id(),item.revision(),State.VERIFIED,note,reviewer));
        }
        return saved;
    }
}
