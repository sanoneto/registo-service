package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.planos.dto.PlanoPagamentoDTO;
import com.aneto.registo_horas_service.planos.dto.TreinoDTO;
import com.aneto.registo_horas_service.planos.mapper.PlanoPagamentoMapper;
import com.aneto.registo_horas_service.planos.mapper.TreinoMapper;
import com.aneto.registo_horas_service.planos.modelos.PlanoPagamento;
import com.aneto.registo_horas_service.planos.queue.EmailProducer;
import com.aneto.registo_horas_service.planos.repository.*;
import com.aneto.registo_horas_service.planos.service.Impl.TreinoServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.aneto.registo_horas_service.planos.modelos.LegacyTrainingDelegation.Operation.RESEND_RECEIPT;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class LegacyTrainingReceiptTest {
    @Test
    void paymentReadOmitsLegacyRecordsWithConflictingOwnership() {
        var packs = mock(PlanoPagamentoRepository.class);
        var mapper = mock(PlanoPagamentoMapper.class);
        var records = mock(TreinoRepository.class);
        var service = new PlanoPagamentoService(packs, mapper, records);
        var pack = PlanoPagamento.builder().id(1L).noSocio("fixture").tipoPack("PACK").aulasPack(4).build();
        var dto = new PlanoPagamentoDTO();
        dto.setAulasPack(4);
        var own = new TreinoDTO();
        own.setNoSocio("fixture");
        var inconsistent = new TreinoDTO();
        inconsistent.setNoSocio("other");
        dto.setRegistosTreino(List.of(own, inconsistent));
        when(packs.findFirstByNoSocioOrderByIdDesc("fixture")).thenReturn(Optional.of(pack));
        when(mapper.toPlanoPagamentoDTO(pack)).thenReturn(dto);
        when(records.sumUsedLessons(1L)).thenReturn(3L);
        assertEquals(List.of(own), service.buscarPlanoAtivo("fixture").orElseThrow().getRegistosTreino());
        assertEquals(new PlanoPagamentoDTO.SaldoAulas(4, 3, 1L, PlanoPagamentoDTO.EstadoPack.ATIVO), dto.getSaldoAulas());
    }

    @Test
    void rejectedReceiptHasNoSideEffectsAndAuthorizedResendDoesNotMutateBalances() {
        var access = mock(LegacyTrainingAccess.class);
        var records = mock(TreinoRepository.class);
        var packs = mock(PlanoPagamentoRepository.class);
        var mapper = mock(PlanoPagamentoMapper.class);
        var pdf = mock(ComprovativoAssinaturaPdfService.class);
        var email = mock(EmailProducer.class);
        var grants = mock(LegacyTrainingDelegationRepository.class);
        var prices = mock(PrecoPtRepository.class);
        var service = new TreinoServiceImpl(records, packs, mapper, mock(TreinoMapper.class), pdf, email,
                access, grants, prices, new com.fasterxml.jackson.databind.ObjectMapper());
        var actor = mock(Authentication.class);
        var scope = new LegacyTrainingAccess.Scope(false, null, UUID.randomUUID());
        var pack = PlanoPagamento.builder().id(1L).noSocio("fixture").nomeSocio("Fixture")
                .packName("4x Fixture").emailSocio("unverified@example.invalid").build();
        when(access.resolve(actor)).thenReturn(scope);
        when(packs.findById(1L)).thenReturn(Optional.of(pack));
        doThrow(new AccessDeniedException("Denied")).when(access).requireWrite(scope, "fixture", RESEND_RECEIPT);
        assertThrows(AccessDeniedException.class, () -> service.reenviarComprovativoAssinaturas(1L, actor));
        verifyNoInteractions(records, pdf, email, grants, prices);

        doNothing().when(access).requireWrite(scope, "fixture", RESEND_RECEIPT);
        when(records.verifiedMemberEmail("fixture")).thenReturn(Optional.of("verified@example.invalid"));
        when(records.findByPlanoPagamentoIdAndNoSocioOrderByIdAsc(1L, "fixture")).thenReturn(List.of());
        var dto = new PlanoPagamentoDTO();
        when(mapper.toPlanoPagamentoDTO(pack)).thenReturn(dto);
        byte[] receipt = {1};
        when(pdf.gerarComprovativoPdf(dto, List.of())).thenReturn(receipt);
        service.reenviarComprovativoAssinaturas(1L, actor);
        verify(email).publishEmailWithAttachment(eq("verified@example.invalid"), anyString(), anyString(),
                anyString(), eq(receipt));
        verify(packs, times(2)).findById(1L);
        verifyNoMoreInteractions(packs);
        verify(records).verifiedMemberEmail("fixture");
        verify(records).findByPlanoPagamentoIdAndNoSocioOrderByIdAsc(1L, "fixture");
        verifyNoMoreInteractions(records);
        verifyNoInteractions(grants, prices);
    }
}
