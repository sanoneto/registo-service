package com.aneto.registo_horas_service.planos.service.Impl;

import com.aneto.registo_horas_service.planos.dto.request.PlanoRequestDTO;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import com.aneto.registo_horas_service.planos.enums.EstadoPedido;
import com.aneto.registo_horas_service.planos.enums.EstadoPlano;
import com.aneto.registo_horas_service.planos.mapper.PlanoMapper;
import com.aneto.registo_horas_service.planos.modelos.Plano;
import com.aneto.registo_horas_service.planos.repository.PlanoRepository;
import com.aneto.registo_horas_service.planos.service.PlanoNotificacaoService;
import com.aneto.registo_horas_service.planos.service.PlanoService;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PlanoServiceImpl implements PlanoService {
    private static final Logger log = LoggerFactory.getLogger(PlanoServiceImpl.class);
    private static final int DIAS_AVISO_EXPIRACAO = 5;
    private static final String UUID_REGEX = "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$";

    private final PlanoRepository repository;

    @Override
    public boolean eligibleAssociationClient(UUID clientId) {
        return repository.clientName(clientId).filter(name -> !name.isBlank()).isPresent();
    }
    private final PlanoMapper mapper;
    private final PlanoNotificacaoService planoNotificacaoService;
    private final EntityManager entityManager;

    @Override
    @Transactional(readOnly = true)
    public Optional<String> historicalTraining(UUID reader, UUID id) {
        return repository.historicalTraining(reader, id);
    }

    @Override
    public boolean eligibleSpecialist(UUID actor) {
        return repository.eligibleSpecialist(actor);
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public boolean claimOpenRequest(UUID id, UUID actor) {
        return repository.claimOpenRequest(id, actor) == 1;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean commercialAccessBlocked(String planId) {
        return repository.accessState(UUID.fromString(planId))
                .map(state -> !"ACTIVE".equals(state)).orElse(false);
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public PlanoResponseDTO lockPlanForUpdate(UUID id) {
        var plan=lockedPlan(id);
        if (plan.getEstadoPedido()==EstadoPedido.PENDENTE && plan.getLink()!=null
                && repository.awaitingClient(plan.getLink())) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "O pedido aguarda a resposta do cliente.");
        }
        return toEnrichedResponse(plan);
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void markReviewedRevisionPending(UUID id) {
        var plan=lockedPlan(id);
        plan.setAprovadoEm(null);
        plan.setAprovadoPor(null);
        plan.setEstadoPedido(EstadoPedido.PENDENTE);
    }

    private Plano lockedPlan(UUID id) {
        return repository.findForUpdate(id)
                .orElseThrow(() -> new NoSuchElementException("Plano não encontrado."));
    }

    @Override
    public boolean legacyRead(UUID id, boolean specialist, String principal) {
        return repository.legacyRead(id, specialist, principal);
    }

    private PlanoResponseDTO toEnrichedResponse(Plano plano) {
        PlanoResponseDTO dto = mapper.toResponse(plano);
        dto.setClienteId(plano.getClienteId());
        dto.setAprovadoEm(plano.getAprovadoEm());
        dto.setAprovadoPor(plano.getAprovadoPor());
        var today=LocalDate.now();
        dto.setDisponivel(plano.isContaAssociada() && plano.getClienteId()!=null
                && plano.getAprovadoEm()!=null && plano.getAprovadoPor()!=null
                && plano.getAprovadoPor().toString().equals(plano.getEspecialista())
                && plano.getEstadoPlano()==EstadoPlano.ATIVO && plano.getEstadoPedido()==EstadoPedido.FINALIZADO
                && plano.getDataInicio()!=null && !today.isBefore(plano.getDataInicio())
                && (plano.getDataFim()==null || !today.isAfter(plano.getDataFim()))
                && repository.accessState(plano.getId()).map("ACTIVE"::equals).orElse(true));
        dto.setDataInicio(plano.getDataInicio() != null ? plano.getDataInicio().toString() : null);
        dto.setDataFim(plano.getDataFim() != null ? plano.getDataFim().toString() : null);
        dto.setDataFechado(plano.getDataFechado() != null ? plano.getDataFechado().toString() : null);
        dto.setDiasRestantes(plano.calcularDiasRestantes());
        dto.setPrestesATerminar(plano.isPrestesATerminar(DIAS_AVISO_EXPIRACAO));
        return dto;
    }

    private void sincronizarCicloEFecho(Plano plano, boolean estavaFechado) {
        boolean agoraFechado = plano.isFechado();

        if (agoraFechado && !estavaFechado) {
            plano.setDataFechado(LocalDateTime.now());
            plano.setEstadoPlano(EstadoPlano.INATIVO);
        } else if (!agoraFechado && estavaFechado) {
            plano.setDataFechado(null);
        }

        if (plano.getEstadoPlano() == EstadoPlano.ATIVO && plano.getEstadoPedido() == EstadoPedido.FINALIZADO
                && plano.getDataInicio() == null) {
            LocalDate hoje = LocalDate.now();
            plano.setDataInicio(hoje);
            // A data final existente pertence ao ciclo e não à transição.
        }
    }

    @Override
    @Transactional
    public PlanoResponseDTO createPlano(PlanoRequestDTO request) {
        log.debug("[createPlano] nomeAluno='{}' | especialista='{}' | estadoPlano={} | estadoPedido={} | link='{}' | semanaCiclo={} | deload={} | contaAssociada={} | alunoTempId='{}'",
                request.getNomeAluno(), request.getEspecialista(), request.getEstadoPlano(),
                request.getEstadoPedido(), request.getLink(), request.getSemanaCiclo(),
                request.isDeload(), request.isContaAssociada(), request.getAlunoTempId());

        Plano plano = mapper.toEntity(request);
        if (plano.isContaAssociada() && plano.getNomeAluno()!=null && plano.getNomeAluno().matches(UUID_REGEX)) {
            UUID client=UUID.fromString(plano.getNomeAluno());
            if (repository.clientName(client).isPresent()) plano.setClienteId(client);
        }
        sincronizarCicloEFecho(plano, false);
        Plano salvo = repository.save(plano);
        log.info("[createPlano] Plano criado | id={} | nomeAluno='{}' | dataFim={}", salvo.getId(), salvo.getNomeAluno(), salvo.getDataFim());
        return toEnrichedResponse(salvo);
    }

    @Override
    @Transactional(readOnly = true)
    public PlanoResponseDTO getByPlanoById(UUID id) {
        log.debug("[getByPlanoById] id={}", id);
        Plano plano = repository.findById(id)
                .orElseThrow(() -> {
                    log.warn("[getByPlanoById] Plano NÃO encontrado na BD | id={}", id);
                    return new NoSuchElementException("Plano não encontrado com o ID: " + id);
                });
        return toEnrichedResponse(plano);
    }

    @Override
    @Transactional
    public void deletePlano(UUID id, String specialist) {
        var row = lockedPlan(id);
        if (specialist == null || !specialist.equals(row.getEspecialista())) {
            throw new org.springframework.security.access.AccessDeniedException("Só o especialista responsável pode eliminar o plano.");
        }
        // Keep the original prescription, ownership, approval and all dependent records.
        row.setRetiradoEm(java.time.Instant.now());
        row.setEstadoPlano(EstadoPlano.INATIVO);
        row.setEstadoPedido(EstadoPedido.FECHADO);
        if (row.getDataFechado() == null) row.setDataFechado(java.time.LocalDateTime.now());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PlanoResponseDTO> listAllOrName(String nomeAluno, String estadoPlanoStr, Pageable pageable,
                                              boolean admin, boolean specialist, String principal) {
        String nomeFiltro = nomeAluno == null || nomeAluno.isBlank() ? null : nomeAluno.trim();
        EstadoPlano estadoPlano = null;
        if (estadoPlanoStr != null && !estadoPlanoStr.isBlank()) {
            try {
                estadoPlano = EstadoPlano.valueOf(estadoPlanoStr.toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                // Older clients may send a filter value unknown to this backend.
            }
        }
        EstadoPedido pedido = switch (estadoPlanoStr == null ? "" : estadoPlanoStr.toUpperCase(java.util.Locale.ROOT)) {
            case "FECHADO" -> EstadoPedido.FECHADO;
            case "PENDENTE" -> EstadoPedido.PENDENTE;
            case "FINALIZADO" -> EstadoPedido.FINALIZADO;
            default -> null;
        };
        var entidadePage = repository.visiblePage(admin, specialist, principal, nomeFiltro, estadoPlano, pedido, pageable);
        var candidates = entidadePage.getContent().stream()
                .filter(p -> specialist && !principal.equals(p.getEspecialista())).map(Plano::getId).toList();
        Set<UUID> historical = candidates.isEmpty() || !principal.matches(UUID_REGEX) ? Set.of()
                : new HashSet<>(repository.historicalIds(UUID.fromString(principal), candidates));
        List<PlanoResponseDTO> dtoList = entidadePage.getContent()
                .stream()
                .map(plan -> {
                    boolean readable = historical.contains(plan.getId());
                    if (specialist && !principal.equals(plan.getEspecialista())) {
                        return PlanoResponseDTO.builder().id(plan.getId().toString())
                                .nomeAluno(readable ? plan.getNomeAluno() : "Plano histórico").consultaHistorica(readable)
                                .estadoPlano(Objects.toString(plan.getEstadoPlano(), null))
                                .estadoPedido(plan.getEstadoPedido() == null ? null : plan.getEstadoPedido().getDescricao())
                                .dataFim(Objects.toString(plan.getDataFim(), null))
                                .dataCreate(Objects.toString(plan.getDataCreate(), null)).build();
                    }
                    var dto=toEnrichedResponse(plan);
                    dto.setResponsavel(specialist && principal.equals(plan.getEspecialista()));
                    if (!admin && !dto.isResponsavel()) {

                        dto.setRecommended(null);
                        dto.setAlunoTempId(null);
                        if (!dto.isDisponivel()) dto.setObjetivo(null);
                    }
                    return dto;
                })
                .collect(Collectors.toCollection(ArrayList::new));

        var dashboardIds = entidadePage.getContent().stream()
                .filter(p -> !specialist || principal.equals(p.getEspecialista())).map(Plano::getId).toList();
        if (!dashboardIds.isEmpty()) {
            var rows = repository.dashboardRows(dashboardIds)
                    .stream().collect(Collectors.toMap(row -> row.getId().toString(), row -> row));
            for (var dto : dtoList) {
                var row = rows.get(dto.getId());
                if (row==null) continue;
                dto.setNomeEspecialista(row.getCoach());
                dto.setNomePraticante(row.getPractitioner());
                dto.setClienteUsername(row.getClientUsername());
                if (Boolean.TRUE.equals(row.getRequestPending()) && (dto.isResponsavel()
                        || (!admin && !specialist && principal.equals(String.valueOf(dto.getClienteId()))))) {
                    dto.setRequestPending(true);
                    dto.setRequestFeedback(row.getRequestFeedback());
                }
                if (!admin && !dto.isResponsavel() && !dto.isDisponivel()) continue;
                dto.setPrograma(row.getProgram());
                dto.setFrequencia(row.getFrequency());
                dto.setDuracaoSessao(row.getDuration());
                dto.setOrigemAcesso(row.getSource());
                dto.setPagamento(row.getPayment());
                dto.setAcesso(row.getAccess());
                dto.setValidadeComercial(row.getUntilDate());
                dto.setRenovacao(row.getRenewal());
            }
        }
        return new org.springframework.data.domain.PageImpl<>(dtoList,pageable,entidadePage.getTotalElements());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean initialAssessmentAvailable(String owner, String specialist) {
        return repository.assignedPractitioners(specialist).stream().anyMatch(p ->
                p.getPublicId().toString().equals(owner) && p.getInitialAssessmentAvailable());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean canPrescribeFor(String owner, String specialist) {
        return repository.assignedPractitioners(specialist).stream()
                .anyMatch(p -> p.getPublicId().toString().equals(owner));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PlanoResponseDTO> findAtivoAndConcluidoByUsername(String username) {
        return repository.findFirstByNomeAlunoAndEstadoPlanoAndEstadoPedidoOrderByDataUpdateDesc(
                username,
                EstadoPlano.ATIVO,
                EstadoPedido.FINALIZADO
        ).map(this::toEnrichedResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> resolveUserPublicIdByUsername(String username) {
        if (username == null || username.isBlank()) {
            return Optional.empty();
        }
        try {
            List<?> rows = entityManager.createNativeQuery(
                            "SELECT CAST(public_id AS varchar) FROM auth.tb_users WHERE username = :username AND enabled = true LIMIT 1"
                    )
                    .setParameter("username", username.trim())
                    .getResultList();
            if (rows.isEmpty() || rows.get(0) == null) {
                return Optional.empty();
            }
            String val = String.valueOf(rows.get(0)).trim();
            return val.isEmpty() ? Optional.empty() : Optional.of(val);
        } catch (Exception e) {
            log.warn("[resolveUserPublicIdByUsername] Erro ao consultar public_id para '{}': {}", username, e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public Optional<String> resolveUsernameByPublicId(String publicId) {
        if (publicId == null || publicId.isBlank()) {
            return Optional.empty();
        }
        try {
            List<?> rows = entityManager.createNativeQuery(
                            "SELECT username FROM auth.tb_users WHERE CAST(public_id AS varchar) = :publicId AND enabled = true LIMIT 1"
                    )
                    .setParameter("publicId", publicId.trim())
                    .getResultList();
            if (rows.isEmpty() || rows.get(0) == null) {
                return Optional.empty();
            }
            String val = String.valueOf(rows.get(0)).trim();
            return val.isEmpty() ? Optional.empty() : Optional.of(val);
        } catch (Exception e) {
            log.warn("[resolveUsernameByPublicId] Erro ao consultar username para '{}': {}", publicId, e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    @Transactional
    public void updatePlano(String uuid, PlanoRequestDTO requestDTO) {
        UUID id = UUID.fromString(uuid);
        Plano plano = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("Plano não encontrado com o ID: " + uuid));

        boolean estavaFechado = plano.isFechado();

        plano.setAprovadoEm(null);
        plano.setAprovadoPor(null);
        plano.setNomeAluno(requestDTO.getNomeAluno());
        plano.setObjetivo(requestDTO.getObjetivo());
        plano.setEspecialista(requestDTO.getEspecialista());
        plano.setEstadoPlano(requestDTO.getEstadoPlano());
        plano.setEstadoPedido(requestDTO.getEstadoPedido());
        plano.setLink(requestDTO.getLink());
        plano.setSemanaCiclo(requestDTO.getSemanaCiclo());
        plano.setDeload(requestDTO.isDeload());
        plano.setContaAssociada(requestDTO.isContaAssociada());
        plano.setAlunoTempId(requestDTO.getAlunoTempId());

        sincronizarCicloEFecho(plano, estavaFechado);

        repository.save(plano);
        log.info("[updatePlano] Plano atualizado | id={} | dataFechado={}", uuid, plano.getDataFechado());
    }


    @Override
    @Transactional
    public void prepararNovoPlanoAtivo(String username) {
        repository.inativarPlanosAtivosPorAluno(username);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PlanoResponseDTO> findAtivoAndConcluidoByAlunoTempId(String alunoTempId) {
        if (alunoTempId == null || alunoTempId.isBlank()) {
            return Optional.empty();
        }
        return repository.findByAlunoTempIdAndEstadoPlanoAndEstadoPedido(
                alunoTempId,
                EstadoPlano.ATIVO,
                EstadoPedido.FINALIZADO
        ).map(this::toEnrichedResponse);
    }

    @Override
    @Transactional
    public void prepararNovoPlanoAtivoPorAlunoTempId(String alunoTempId) {
        repository.inativarPlanosAtivosPorAlunoTempId(alunoTempId);
    }

    @Override
    @Transactional
    public PlanoResponseDTO reativarPlanoAposPagamento(UUID planId, int meses) {
        Plano plano = repository.findById(planId)
                .orElseThrow(() -> new NoSuchElementException("Plano não encontrado com o ID: " + planId));

        if (!"ACTIVE".equals(repository.accessState(planId).orElse(null)) || !plano.isFechado())
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
                    "Reativação requer um plano fechado com acesso confirmado pelo Billing.");
        plano.setDataFechado(null);
        plano.setEstadoPlano(EstadoPlano.ATIVO);
        plano.setEstadoPedido(EstadoPedido.FINALIZADO);

        Plano salvo = repository.save(plano);
        log.info("Plano reaberto sem alterar o ciclo: {}",salvo.getId());
        return toEnrichedResponse(salvo);
    }

    /**
     * Job diário (02:00) para avisar expiração próxima e fechar planos vencidos sem pagamento.
     */
    @Scheduled(cron = "0 0 2 * * *", zone = "Europe/Lisbon")
    @Transactional
    public void verificarPlanosMensais() {
        LocalDate hoje = LocalDate.now();
        List<Plano> todos = repository.findAll();

        var linked = todos.isEmpty() ? Set.<UUID>of() : repository.linkedPlans();
        for (Plano plano : todos) {
            if (plano.getDataFim() == null || plano.isFechado()) continue;
            // Linked plans retain their cycle. Only Billing determines their commercial validity.
            if (linked.contains(plano.getId())) continue;

            if (plano.getDataFim().isBefore(hoje)) {
                plano.setEstadoPlano(EstadoPlano.INATIVO);
                plano.setEstadoPedido(EstadoPedido.FECHADO);
                plano.setDataFechado(LocalDateTime.now());
                repository.save(plano);
                log.warn("[verificarPlanosMensais] Plano FECHADO por fim de mensalidade | id={} | aluno='{}' | dataFim={} | dataFechado={}",
                        plano.getId(), plano.getNomeAluno(), plano.getDataFim(), plano.getDataFechado());

                planoNotificacaoService.notificarPlanoFechado(plano);
            } else if (plano.isPrestesATerminar(DIAS_AVISO_EXPIRACAO)) {
                Long diasRestantes = plano.calcularDiasRestantes();
                log.info("[verificarPlanosMensais] Plano prestes a terminar ({} dias) | id={} | aluno='{}' | dataFim={}",
                        diasRestantes, plano.getId(), plano.getNomeAluno(), plano.getDataFim());

                if (diasRestantes != null) {
                    planoNotificacaoService.notificarPlanoPrestesATerminar(plano, diasRestantes);
                }
            }
        }
    }
}
