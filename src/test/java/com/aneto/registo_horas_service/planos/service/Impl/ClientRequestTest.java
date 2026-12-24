package com.aneto.registo_horas_service.planos.service.Impl;

import com.aneto.registo_horas_service.planos.dto.ClinicalScreening;
import com.aneto.registo_horas_service.planos.dto.request.UserProfileRequest;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.enums.EstadoPedido;
import com.aneto.registo_horas_service.planos.service.ClinicalEligibilityService;
import com.aneto.registo_horas_service.planos.service.ProfileValidationService;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ClientRequestTest {
    @Mock PlanoRegistoHelper records;
    @Mock PlanoStorage storage;
    @Spy ProfileValidationService validation;
    @Spy ClinicalEligibilityService eligibility;
    @InjectMocks TrainingPlanServiceImpl service;
    private final UUID client = UUID.randomUUID();
    private final UserProfileRequest profile = UserProfileRequest.builder().age(35).weightKg(70d)
            .heightCm(170d).exerciseHistory("sedentary").frequencyPerWeek(2).objective("Força").build();

    @BeforeEach void setup() {
        ReflectionTestUtils.setField(service,"s3Folder","test/");
    }

    @Test void missingScreeningCannotCreateRequest() {
        assertThrows(IllegalArgumentException.class, () -> service.submitRequest(profile,client.toString()));
        verifyNoInteractions(records,storage);
    }

    @Test void symptomsRequireProfessionalReviewAndNeverTriggerGeneration() {
        profile.setClinicalScreening(new ClinicalScreening(false,true,false,ClinicalScreening.FunctionalCapacity.UNKNOWN));
        when(records.upsert(eq(client.toString()),same(profile),anyString(),isNull(),eq(1),eq(false),
                eq(EstadoPedido.PENDENTE),isNull(),isNull())).thenReturn(PlanoResponseDTO.builder().clienteId(client).build());
        service.submitRequest(profile,client.toString());
        var saved=ArgumentCaptor.forClass(TrainingPlanResponse.class);
        verify(storage).save(anyString(),saved.capture());
        var request=saved.getValue();
        assertTrue(request.getPlan().isEmpty());
        assertTrue(request.getUserProfile().getClinicalScreening().concerningSymptoms());
        assertTrue(request.getReviewRequiredForEdits());
        assertNull(request.getClinicalReview());
        when(storage.load("request")).thenReturn(Optional.of(request));
        assertEquals("AGUARDA_REVISAO",service.loadFromS3("request").orElseThrow().getValidationStatus());
    }
}
