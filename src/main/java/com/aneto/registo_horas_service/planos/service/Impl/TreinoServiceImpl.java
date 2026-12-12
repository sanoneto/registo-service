package com.aneto.registo_horas_service.planos.service.Impl;

import com.aneto.registo_horas_service.planos.dto.ComplexTrainingSaveDTO;
import com.aneto.registo_horas_service.planos.dto.PlanoPagamentoDTO;
import com.aneto.registo_horas_service.planos.dto.TreinoDTO;
import com.aneto.registo_horas_service.planos.mapper.PlanoPagamentoMapper;
import com.aneto.registo_horas_service.planos.mapper.TreinoMapper;
import com.aneto.registo_horas_service.planos.modelos.PlanoPagamento;
import com.aneto.registo_horas_service.planos.modelos.Treino;
import com.aneto.registo_horas_service.planos.queue.EmailProducer;
import com.aneto.registo_horas_service.planos.repository.PlanoPagamentoRepository;
import com.aneto.registo_horas_service.planos.repository.TreinoRepository;
import com.aneto.registo_horas_service.planos.service.ComprovativoAssinaturaPdfService;
import com.aneto.registo_horas_service.planos.service.TreinoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import org.springframework.security.core.Authentication;


import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.HexFormat;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import com.aneto.registo_horas_service.planos.repository.LegacyTrainingDelegationRepository;
import com.aneto.registo_horas_service.planos.repository.PrecoPtRepository;
import com.aneto.registo_horas_service.planos.service.LegacyTrainingAccess;
import com.aneto.registo_horas_service.planos.service.PlanoPagamentoService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import com.aneto.registo_horas_service.planos.modelos.LegacyTrainingDelegation.Operation;
import static com.aneto.registo_horas_service.planos.modelos.LegacyTrainingDelegation.Operation.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class TreinoServiceImpl implements TreinoService {

    private final TreinoRepository treinoRepo;
    private final PlanoPagamentoRepository planoRepo;

    private final PlanoPagamentoMapper planoMapper;
    private final TreinoMapper treinoMapper;

    private final ComprovativoAssinaturaPdfService comprovativoPdfService;
    private final EmailProducer emailProducer;

    private final LegacyTrainingAccess access;
    private final LegacyTrainingDelegationRepository delegations;
    private final PrecoPtRepository prices;
    private final ObjectMapper json;

    @Transactional
    public List<Treino> salvarLista(List<Treino> registros, Authentication actor) {
        if (registros == null || registros.isEmpty()) throw invalid();
        var scope = access.resolve(actor);
        var saved = new ArrayList<Treino>();
        for (Treino input : registros) {
            if (input.getId() == null) {
                var dto = treinoMapper.toTreinoDTO(input);
                lockMember(scope, member(dto.getNoSocio()), CREATE_RECORD);
                saved.add(record(dto));
            } else {
                Treino current = treinoRepo.findById(input.getId()).orElseThrow(LegacyTrainingAccess::denied);
                String owner = member(current.getNoSocio());
                if (current.getPlanoPagamento() == null || !owner.equals(current.getPlanoPagamento().getNoSocio())) {
                    throw LegacyTrainingAccess.denied();
                }
                lockMember(scope, owner, EDIT_RECORD);
                if (!owner.equals(input.getNoSocio())) throw LegacyTrainingAccess.denied();
                // Editing a signed legacy entry cannot change its financial fields or ownership.
                current.setAssinatura(input.getAssinatura());
                saved.add(current);
            }
        }
        return saved;
    }

    @Transactional
    public void salvarTudoComCalculo(ComplexTrainingSaveDTO dto, Authentication actor, UUID key) {
        var scope = access.resolve(actor);
        var payments = dto.getPayments() == null ? List.<PlanoPagamentoDTO>of() : dto.getPayments();
        var trainings = dto.getTrainings() == null ? List.<TreinoDTO>of() : dto.getTrainings();
        if (payments.size() > 1 || trainings.size() > 100 || (payments.isEmpty() && trainings.isEmpty())) throw invalid();

        String owner = member(payments.isEmpty() ? trainings.getFirst().getNoSocio() : payments.getFirst().getNoSocio());
        if (trainings.stream().anyMatch(t -> !owner.equals(t.getNoSocio()))) throw invalid();
        if (!payments.isEmpty()) access.requireWrite(scope, owner, CREATE_PAYMENT);
        if (!trainings.isEmpty()) access.requireWrite(scope, owner, CREATE_RECORD);
        lockMember(owner);
        if (!payments.isEmpty() && isPurchaseReplay(actor, key, dto)) return;
        if (payments.isEmpty() && dto.getExpectedPackId() != null
                && planoRepo.findFirstByNoSocioOrderByIdDesc(owner)
                        .filter(pack -> dto.getExpectedPackId().equals(pack.getId())).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "O pack activo mudou. Actualize o saldo.");
        }

        PlanoPagamento affected = null;
        if (!payments.isEmpty()) affected = createPayment(payments.getFirst(), owner);
        for (var entry : trainings) {
            affected = record(entry).getPlanoPagamento();
        }
        if (affected != null && access.canWrite(scope, owner, RESEND_RECEIPT)) {
            var receipt = affected;
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    enviarComprovativoPorEmail(receipt);
                }
            });
        }
    }

    private PlanoPagamento createPayment(PlanoPagamentoDTO payment, String owner) {
        if (payment.getId() != null || payment.getDataPack() == null || payment.getPackName() == null) throw invalid();
        var price = prices.findByNomePackIgnoreCase(payment.getPackName()).orElseThrow(TreinoServiceImpl::invalid);
        if (!Double.isFinite(payment.getValor()) || payment.getValor() < 0
                || Double.compare(price.getValor(), payment.getValor()) != 0
                || price.getTipo() == null || !price.getTipo().equalsIgnoreCase(payment.getTipoPack())) throw invalid();
        var canonical = new PlanoPagamentoDTO();
        canonical.setPackName(price.getNomePack());
        int lessons = price.getAulas();
        if ("PACK".equalsIgnoreCase(price.getTipo()) && (lessons <= 0 || payment.getAulasPack() != lessons)) throw invalid();
        canonical.setAulasPack(lessons);
        canonical.setTipoPack(price.getTipo());
        canonical.setValor(price.getValor());
        canonical.setNoSocio(owner);
        canonical.setNomeSocio(payment.getNomeSocio());
        canonical.setDataPack(payment.getDataPack());
        canonical.setAssinatura(payment.getAssinatura());
        canonical.setEmailSocio(treinoRepo.verifiedMemberEmail(owner).orElse(null));
        return planoRepo.saveAndFlush(planoMapper.toPlanoPagamento(canonical));
    }

    private boolean isPurchaseReplay(Authentication actor, UUID key, ComplexTrainingSaveDTO dto) {
        if (key == null) throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED,
                "Actualize a aplicação antes de comprar o pack. A compra não foi registada.");
        final String fingerprint;
        try {
            fingerprint = HexFormat.of().formatHex(digest(actor.getName() + "\n" + json.writeValueAsString(dto)));
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw invalid();
        }
        if (delegations.reservePurchase(key, fingerprint) == 1) return false;
        if (fingerprint.equals(delegations.purchaseFingerprint(key))) return true;
        throw new ResponseStatusException(HttpStatus.CONFLICT, "Chave de idempotência já utilizada com outro pedido.");
    }

    private Treino record(TreinoDTO entry) {
        if (entry.getId() != null || entry.getData() == null || entry.getHora() == null
                || entry.getAulasFeitas() < 1) throw invalid();
        final String hour;
        try {
            hour = java.time.LocalTime.parse(entry.getHora().trim()).toString();
        } catch (java.time.format.DateTimeParseException ex) {
            throw invalid();
        }
        String owner = member(entry.getNoSocio());
        var pack = planoRepo.findFirstByNoSocioOrderByIdDesc(owner).orElseThrow(TreinoServiceImpl::invalid);
        if (!owner.equals(pack.getNoSocio())) throw LegacyTrainingAccess.denied();
        if (treinoRepo.existsByNoSocioAndDataAndHora(owner, entry.getData(), hour)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Sessão já registada.");
        }
        long used = treinoRepo.sumUsedLessons(pack.getId()) + entry.getAulasFeitas();
        boolean limited = "PACK".equalsIgnoreCase(pack.getTipoPack());
        int acquired = PlanoPagamentoService.resolverAulasPack(pack);
        if (limited && used > acquired) throw new ResponseStatusException(HttpStatus.CONFLICT, "Saldo insuficiente.");
        var t = treinoMapper.ToTreino(entry);
        t.setHora(hour);
        t.setNomeSocio(pack.getNomeSocio());
        t.setPlanoPagamento(pack);
        t.setPackName(pack.getPackName());
        t.setValor(pack.getValor());
        t.setPackValor(pack.getValor());
        t.setAulasPack(acquired);
        t.setSaldo(limited ? (int) (acquired - used) : 999);
        return treinoRepo.saveAndFlush(t);
    }

    @Override
    @Transactional
    public void reenviarComprovativoAssinaturas(Long id, Authentication actor) {
        var scope = access.resolve(actor);
        var pack = planoRepo.findById(id).orElseThrow(LegacyTrainingAccess::denied);
        access.requireWrite(scope, pack.getNoSocio(), RESEND_RECEIPT);
        enviarComprovativoPorEmail(pack);
    }

    private void lockMember(LegacyTrainingAccess.Scope scope, String owner, Operation operation) {
        access.requireWrite(scope, owner, operation);
        lockMember(owner);
    }

    private void lockMember(String owner) {
        delegations.prepareGuard(owner);
        delegations.lockMember(owner);
    }

    private static String member(String owner) {
        if (owner == null || owner.isBlank() || owner.length() > 255 || !owner.equals(owner.trim())) throw invalid();
        return owner;
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dados de treino ou pagamento inválidos.");
    }

    private static byte[] digest(String key) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private void enviarComprovativoPorEmail(PlanoPagamento plano) {
        try {
            String emailDestino = treinoRepo.verifiedMemberEmail(plano.getNoSocio()).orElse(null);
            if (emailDestino == null || emailDestino.isBlank()) {
                log.warn("Nenhum e-mail encontrado para o sócio {} ({}). Comprovativo PDF não enviado.",
                        plano.getNomeSocio(), plano.getNoSocio());
                return;
            }

            List<TreinoDTO> treinosDoPlano = treinoRepo.findByPlanoPagamentoIdAndNoSocioOrderByIdAsc(
                            plano.getId(), plano.getNoSocio())
                    .stream()
                    .map(treinoMapper::toTreinoDTO)
                    .collect(Collectors.toList());

            PlanoPagamentoDTO planoDTO = planoMapper.toPlanoPagamentoDTO(plano);
            planoDTO.setRegistosTreino(treinosDoPlano);

            byte[] pdfBytes = comprovativoPdfService.gerarComprovativoPdf(planoDTO, treinosDoPlano);

            String subject = "ProAct — Comprovativo Assinado (" + plano.getPackName() + ")";
            String body = "Olá " + plano.getNomeSocio() + ",\n\n" +
                    "Segue em anexo o comprovativo digital atualizado do seu pack \"" + plano.getPackName() + "\" com os registos assinados.\n\n" +
                    "Com os melhores cumprimentos,\nEquipa ProAct";
            String fileName = "Comprovativo_ProAct_" + plano.getNoSocio() + ".pdf";

            emailProducer.publishEmailWithAttachment(
                    emailDestino.trim(),
                    subject,
                    body,
                    fileName,
                    pdfBytes
            );
        } catch (Exception e) {
            log.error("Erro ao gerar/publicar comprovativo PDF por e-mail para o sócio {}: {}",
                    plano.getNoSocio(), e.getMessage(), e);
        }
    }

    @Transactional(readOnly = true)
    public Page<Treino> listarTodosPaginado(String termo, Pageable paginacao) {
        if (termo == null || termo.trim().isEmpty()) {
            return treinoRepo.findAll(paginacao);
        }
        return treinoRepo.findByNoSocioContainingIgnoreCaseOrPlanoPagamentoNomeSocioContainingIgnoreCase(termo, termo, paginacao);
    }

    @Transactional
    public boolean eliminarRegisto(Long id) {
        var target = treinoRepo.findById(id);
        if (target.isEmpty()) return false;
        lockMember(member(target.get().getNoSocio()));
        treinoRepo.deleteById(id);
        return true;
    }
}
