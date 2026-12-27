package com.aneto.registo_horas_service.planos.service.Impl;

import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.modelos.PlanoDados;
import com.aneto.registo_horas_service.planos.repository.PlanoDadosRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Substitui o PlanoS3Storage: a "key" continua a ser o link do plano,
 * mas o JSON passa a viver na tabela registos.plano_dados.
 */
@Component
@RequiredArgsConstructor
public class PlanoDbStorage {

    private static final Logger log = LoggerFactory.getLogger(PlanoDbStorage.class);

    private final PlanoDadosRepository repository;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public Optional<TrainingPlanResponse> load(String key) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        return repository.findById(key).map(this::deserialize);
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public Optional<TrainingPlanResponse> loadForExecution(String key) {
        return key == null || key.isBlank() ? Optional.empty() : repository.findForExecution(key).map(this::deserialize);
    }

    @Transactional(readOnly = true)
    public java.util.Map<String,TrainingPlanResponse> snapshots(java.util.List<String> links) {
        var result = new java.util.HashMap<String,TrainingPlanResponse>();
        for (PlanoDados row : repository.findAllById(links)) {
            var content=deserialize(row);
            if(content!=null) result.put(row.getLink(),content);
        }
        return result;
    }

    private TrainingPlanResponse deserialize(PlanoDados row) {
        try {
            return objectMapper.treeToValue(row.getDados(), TrainingPlanResponse.class);
        } catch (JsonProcessingException e) {
            log.error("JSON do plano inválido para a chave '{}'.", row.getLink());
            return null;
        }
    }

    /** Equivalente a sobrescrever o ficheiro no S3: cria ou substitui. */
    // Update only the review envelope. Keep historical JSON, owner and unknown fields intact.
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void recordHistoricalReview(String key, TrainingPlanResponse.ClinicalReview review) {
        var row = repository.findForExecution(key).orElseThrow();
        var data = ((com.fasterxml.jackson.databind.node.ObjectNode) row.getDados()).deepCopy();
        data.set("clinicalReview", objectMapper.valueToTree(review));
        data.put("validationStatus", "REVISTO_POR_PROFISSIONAL");
        data.put("reviewRequiredForEdits", true);
        row.setDados(data);
    }

    @Transactional
    public void save(String key, TrainingPlanResponse plan) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("Chave do plano vazia.");
        }
        JsonNode node = objectMapper.valueToTree(plan);
        String subject = plan.getDeterministicPrescription() == null
                ? plan.getUserProfile().getStudentName() : plan.getUserProfile().getStudentUsername();
        repository.save(new PlanoDados(key, node, null, subject));
    }

    @Transactional(readOnly = true)
    public boolean existe(String key) {
        return key != null && repository.existsById(key);
    }
}