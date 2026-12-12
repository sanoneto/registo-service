package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.ExerciseClassificationDraft;
import com.aneto.registo_horas_service.planos.modelos.ExerciseClassificationBudget;
import com.aneto.registo_horas_service.planos.modelos.ExerciseClassificationProposal;
import com.aneto.registo_horas_service.planos.modelos.Exercises;
import com.aneto.registo_horas_service.planos.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExerciseClassificationProviderTest {
    @Test
    void acceptsOnlyRequestedIdsAndStagesWithoutApplyingMetadata() throws Exception {
        var exercises = mock(ExerciseRepository.class);
        var metadata = mock(ExerciseCatalogMetadataRepository.class);
        var proposals = mock(ExerciseClassificationProposalRepository.class);
        var budget = mock(ExerciseClassificationBudgetRepository.class);
        ObjectProvider<ChatModel> ai = mock(ObjectProvider.class);
        var model = mock(ChatModel.class);
        var json = new ObjectMapper();
        when(ai.getIfAvailable()).thenReturn(model);
        when(proposals.classifiedIds()).thenReturn(List.of());
        when(proposals.saveAll(anyList())).thenAnswer(call -> call.getArgument(0));
        when(budget.lockPilot()).thenReturn(Optional.of(mock(ExerciseClassificationBudget.class)));
        when(exercises.findAllById(Set.of(0L))).thenReturn(List.of(Exercises.builder()
                .id(0L).name("Fixture").category("PEITO").videoUrl("private-video-reference").build()));
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var service = new ExerciseClassificationService(exercises, metadata, proposals, budget,
                    mock(ExerciseMetadataService.class), ai, json, factory.getValidator(), mock(ExerciseVideoReviewService.class));
            ReflectionTestUtils.setField(service, "providerEnabled", true);
            ReflectionTestUtils.setField(service, "model", "fixture-model");
            var good = draft(0L, json);
            var wrongId = draft(1L, json);
            when(model.call(any(Prompt.class)))
                    .thenReturn(response(wrongId, json), response(good, json));
            assertThrows(ResponseStatusException.class, () -> service.generate(Set.of(0L), "admin-fixture"));
            verify(proposals, never()).saveAll(anyList());
            var staged = service.generate(Set.of(0L), "admin-fixture");
            assertEquals(1, staged.size());
            assertEquals(ExerciseClassificationProposal.Origin.MODEL_PROVIDER, staged.getFirst().getOrigin());
            assertEquals("catalog-2b-pilot-v1/fixture-model", staged.getFirst().getVersion());
            assertFalse(staged.getFirst().getProposal().has("state"));
            verify(metadata, never()).save(any());
            var prompt = org.mockito.ArgumentCaptor.forClass(Prompt.class);
            verify(model, times(2)).call(prompt.capture());
            assertFalse(prompt.getValue().getContents().contains("private-video-reference"));
        }
    }

    private ExerciseClassificationDraft draft(long id, ObjectMapper json) throws Exception {
        var meta = json.valueToTree(ExerciseMetadataServiceTest.fixture());
        ((com.fasterxml.jackson.databind.node.ObjectNode) meta).putArray("references")
                .add(ExerciseClassificationService.SOURCES.get("NASM_OPT").url());
        var data = json.treeToValue(meta, com.aneto.registo_horas_service.planos.dto.ExerciseMetadata.class);
        return new ExerciseClassificationDraft(id, "Proposta de movimento", "Justificação da proposta",
                Set.of("optPhases"), Set.of("NASM_OPT"), data, Set.of());
    }

    private ChatResponse response(ExerciseClassificationDraft draft, ObjectMapper json) throws Exception {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(
                json.writeValueAsString(Map.of("proposals", List.of(draft)))))));
    }
}
