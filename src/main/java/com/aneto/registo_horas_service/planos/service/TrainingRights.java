package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.enums.EstadoPedido;
import com.aneto.registo_horas_service.planos.repository.TrainingRightRepository;
import com.aneto.registo_horas_service.planos.service.Impl.PlanoRegistoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@Service
@RequiredArgsConstructor
public class TrainingRights {
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private CommercialSimulation simulation;
    private final TrainingRightRepository rights;
    private final TrainingPlanService training;
    private final PlanoService plans;
    private final PlanoRegistoHelper records;
    private final TrainingExecutionAuthorization authorization;
    private final ObjectMapper json;

    public record Summary(long available, List<TrainingRightRepository.Balance> plans) {}

    @Transactional(readOnly=true)
    public Summary summary(UUID client) {
        return new Summary(rights.available(client), rights.balances(client));
    }

    @Transactional
    public void configure(UUID client,Integer active,Integer monthly,int extra) {
        if (extra<0 || extra>100 || (active!=null && active<0) || (monthly!=null && monthly<0))
            throw new IllegalArgumentException("Limites inválidos.");
        if (rights.configure(client,active,monthly,extra)!=1) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    private String fingerprint(UserProfileRequest profile, UUID target) {
        try {
            var bytes=json.writeValueAsBytes(Arrays.asList(profile,target,profile.getRequestedSpecialistId()));
            return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException | com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Pedido inválido.",e);
        }
    }

    @Transactional
    public PlanoResponseDTO submit(UserProfileRequest profile,UUID client,UUID target,UUID command,Authentication actor) {
        if (command==null) throw new IllegalArgumentException("O pedido requer Idempotency-Key.");
        UUID actorId=UUID.fromString(authorization.requireIdentity(actor));
        boolean professional=authorization.hasRole(actor,"ESPECIALISTA");
        if (!professional && (target!=null || !client.equals(actorId)
                || !(authorization.hasRole(actor,"USER") || authorization.hasRole(actor,"ESTAGIARIO"))))
            throw authorization.inaccessiblePlan();
        com.aneto.registo_horas_service.planos.modelos.WeeklyRules.validate(profile);
        var digest=fingerprint(profile,target);
        if (rights.start(actorId,command,client,digest)==0) {
            var id=rights.replay(actorId,command,client,digest)
                    .orElseThrow(()->conflict("Chave já utilizada para outro pedido."));
            var prior=plans.getByPlanoById(id);
            if (!client.equals(prior.getClienteId())) throw authorization.inaccessiblePlan();
            if (professional) authorization.requirePublisher(prior,actor);
            return prior;
        }
        PlanoResponseDTO result=professional ? generate(profile,client,target,command,actor)
                : training.submitRequest(profile,client.toString());
        if (rights.complete(actorId,command,UUID.fromString(result.getId()))!=1)
            throw conflict("Pedido não confirmado.");
        return result;
    }

    private PlanoResponseDTO generate(UserProfileRequest profile, UUID client, UUID target, UUID command, Authentication actor) {
        var owner=client.toString();
        profile.setStudentUsername(owner);
        profile.setStudentName(null);
        profile.setAlunoTempId(null);
        var intake = profile.getPrescriptionIntake();
        boolean external = intake!=null && intake.initialAssessment()!=null && intake.initialAssessment().external()!=null;
        if (external && (target!=null || !plans.initialAssessmentAvailable(owner,actor.getName())))
            throw FitnessRoutes.denied("INITIAL_ASSESSMENT_NOT_APPLICABLE");
        if (target==null) {
            if (!plans.canPrescribeFor(owner,actor.getName())) throw authorization.inaccessiblePlan();
            var proposal=records.upsert(owner,profile,"planos/"+owner+"/plan/"+UUID.randomUUID()+".json",
                    null,1,false,EstadoPedido.PENDENTE,null,actor.getName());
            target=UUID.fromString(proposal.getId());
        } else {
            var locked=plans.lockPlanForUpdate(target);
            authorization.requirePublisher(locked,actor);
            if (!client.equals(locked.getClienteId()) || !locked.isContaAssociada()
                    || !Set.of("PENDENTE","FINALIZADO").contains(locked.getEstadoPedido()))
                throw authorization.inaccessiblePlan();
            if (rights.archive(client,target,UUID.fromString(actor.getName()),command)!=1)
                throw conflict("Sem versão recuperável.");
        }
        final UUID id=target;
        // A reserva e a nova versão são confirmadas juntas. Qualquer falha reverte também a reserva.
        if (rights.balances(client).stream().noneMatch(r->id.equals(r.getPlanId()) && r.getRemaining()>0)
                || rights.debit(client,id)!=1) throw conflict("Sem gerações disponíveis para este plano.");
        var generated=external ? ExternalObservationPolicy.generate(owner,actor.getName(),id.toString(),
                () -> training.getOrGeneratePlan(profile,owner,id.toString())) : simulation==null ? training.getOrGeneratePlan(profile,owner,id.toString())
                : simulation.commercial(command,()->training.getOrGeneratePlan(profile,owner,id.toString()));
        if (generated==null || ((generated.getPlan()==null || generated.getPlan().isEmpty())
                && (generated.getClinicalPlan()==null || generated.getClinicalPlan().isEmpty())))
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Geração sem conteúdo.");
        plans.markReviewedRevisionPending(id);
        // Preserve the exact pending generation even if the specialist edits it before regenerating.
        if (generated.getDeterministicPrescription()!=null &&
            rights.snapshotGeneration(client,id,UUID.fromString(authorization.requireIdentity(actor)),UUID.randomUUID(),command)!=1)
            throw conflict("Não foi possível preservar a versão gerada.");
        return plans.getByPlanoById(id);
    }

    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT,reason);
    }
}
