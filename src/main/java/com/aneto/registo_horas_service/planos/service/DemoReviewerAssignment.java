package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Capacity;
import com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.Level;
import com.aneto.registo_horas_service.planos.dto.Prescription.*;
import com.aneto.registo_horas_service.planos.dto.TrainingDay;
import com.aneto.registo_horas_service.planos.dto.TrainingExercise;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.enums.EstadoPedido;
import com.aneto.registo_horas_service.planos.modelos.Exercises;
import com.aneto.registo_horas_service.planos.repository.ExerciseCatalogMetadataRepository;
import com.aneto.registo_horas_service.planos.repository.ExerciseRepository;
import com.aneto.registo_horas_service.planos.service.Impl.PlanoDbStorage;
import com.aneto.registo_horas_service.planos.service.Impl.PlanoRegistoHelper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
@org.springframework.context.annotation.Import(PrescriptionGeneration.class)
@Profile("(dev | test) & !prod & !production")
@ConditionalOnProperty(name = "training.prescription.persistence", havingValue = "true")
@RequiredArgsConstructor
public class DemoReviewerAssignment {
    private final TrainingExecutionAuthorization authorization;
    private final PlanoService plans;
    private final PlanoDbStorage storage;
    private final EntityManager entityManager;

    @Transactional
    public PlanoResponseDTO assignDemoReviewer(UUID planId, UUID reviewerId, Authentication actor) {
        String administrator = authorization.requireIdentity(actor);
        if (!authorization.hasRole(actor, "ADMIN")) throw authorization.inaccessiblePlan();

        var current = authorization.loadPlan(planId, true);
        if (current.getClienteId()!=null || !current.isContaAssociada() || !("phase71/demo/" + planId).equals(current.getLink())
                || EstadoPedido.fromDescricao(current.getEstadoPedido()) != EstadoPedido.PENDENTE
                || storage.load(current.getLink()).filter(plan -> plan.getDeterministicPrescription() != null
                        && plan.getClinicalReview() == null).isEmpty()) {
            throw authorization.inaccessiblePlan();
        }
        String reviewer = reviewerId.toString();
        if (reviewer.equals(current.getEspecialista())) return current;
        if (!"Sem Especialista".equals(current.getEspecialista())) throw authorization.inaccessiblePlan();

        boolean eligible = !entityManager.createNativeQuery("""
                SELECT 1 FROM auth.tb_users
                WHERE public_id = :reviewer AND enabled AND CAST(role AS text) = 'ESPECIALISTA'
                """).setParameter("reviewer", reviewerId).getResultList().isEmpty();
        if (!eligible) throw authorization.inaccessiblePlan();

        var update = com.aneto.registo_horas_service.planos.dto.request.PlanoRequestDTO.builder()
                .nomeAluno(current.getNomeAluno()).objetivo(current.getObjetivo()).especialista(reviewer)
                .estadoPlano(com.aneto.registo_horas_service.planos.enums.EstadoPlano.valueOf(current.getEstadoPlano()))
                .estadoPedido(EstadoPedido.PENDENTE).link(current.getLink()).recommended(current.getRecommended())
                .semanaCiclo(current.getSemanaCiclo()).deload(current.isDeload()).contaAssociada(true).build();
        plans.updatePlano(planId.toString(), update);
        org.slf4j.LoggerFactory.getLogger(DemoReviewerAssignment.class)
                .info("dev_plan_reviewer_assigned plan={} actor={} reviewer={}", planId, administrator, reviewer);
        return plans.getByPlanoById(planId);
    }
}
