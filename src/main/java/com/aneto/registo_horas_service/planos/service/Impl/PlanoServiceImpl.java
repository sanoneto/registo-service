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
import org.springframework.data.domain.PageImpl;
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
    private final PlanoMapper mapper;
    private final PlanoNotificacaoService planoNotificacaoService;
    private final EntityManager entityManager;

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public PlanoResponseDTO lockPlanForUpdate(UUID id) {
        return toEnrichedResponse(lockedPlan(id));
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void markReviewedRevisionPending(UUID id) {
        lockedPlan(id).setEstadoPedido(EstadoPedido.PENDENTE);
    }

    private Plano lockedPlan(UUID id) {
        return repository.findForUpdate(id)
                .orElseThrow(() -> new NoSuchElementException("Plano não encontrado."));
    }

    private PlanoResponseDTO toEnrichedResponse(Plano plano) {
        PlanoResponseDTO dto = mapper.toResponse(plano);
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

        if (plano.getEstadoPlano() == EstadoPlano.ATIVO && plano.getDataInicio() == null) {
            LocalDate hoje = LocalDate.now();
            plano.setDataInicio(hoje);
            plano.setDataFim(hoje.plusMonths(1));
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
    public void deletePlano(UUID id) {
        log.debug("[deletePlano] id={}", id);
        if (!repository.existsById(id)) {
            log.warn("[deletePlano] Plano não encontrado para apagar | id={}", id);
            throw new RuntimeException("Não é possível Deletar: Plano não encontrado");
        }
        repository.deleteById(id);
        log.info("[deletePlano] Plano apagado | id={}", id);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PlanoResponseDTO> listAllOrName(String nomeAluno, String estadoPlanoStr, Pageable pageable, List<String> roles, String usernameLogado) {
        Page<Plano> entidadePage;

        String nomeFiltro = (nomeAluno != null && !nomeAluno.trim().isEmpty()) ? nomeAluno.trim() : null;
        boolean temNome = nomeFiltro != null;

        EstadoPlano estadoPlano = null;
        if (estadoPlanoStr != null && !estadoPlanoStr.isBlank()) {
            try {
                estadoPlano = EstadoPlano.valueOf(estadoPlanoStr.toUpperCase());
            } catch (IllegalArgumentException e) {
                log.warn("[listAllOrName] estadoPlano inválido ('{}') — ignorado.", estadoPlanoStr);
            }
        }
        boolean temEstado = estadoPlano != null;

        if (roles.contains("ROLE_ADMIN")) {
            if (temNome && temEstado) {
                entidadePage = repository.findByNomeAlunoContainingIgnoreCaseAndEstadoPlano(nomeFiltro, estadoPlano, pageable);
            } else if (temNome) {
                entidadePage = repository.findByNomeAlunoContainingIgnoreCase(nomeFiltro, pageable);
            } else if (temEstado) {
                entidadePage = repository.findByEstadoPlano(estadoPlano, pageable);
            } else {
                assert pageable != null;
                entidadePage = repository.findAll(pageable);
            }
        } else if (roles.contains("ROLE_ESPECIALISTA")) {
            entidadePage = temEstado
                    ? repository.findForEspecialista(usernameLogado, estadoPlano, nomeFiltro, pageable)
                    : repository.findForEspecialista(usernameLogado, nomeFiltro, pageable);
        } else {
            String logadoTrimmed = (usernameLogado != null && !usernameLogado.isBlank()) ? usernameLogado.trim() : null;
            boolean logadoEhUuid = logadoTrimmed != null && logadoTrimmed.matches(UUID_REGEX);

            String alunoTempIdFiltro = logadoEhUuid ? logadoTrimmed : null;
            String nomeAlunoFiltro = null;

            if (temNome && !nomeFiltro.matches(UUID_REGEX)) {
                nomeAlunoFiltro = nomeFiltro;
            } else if (!logadoEhUuid && logadoTrimmed != null) {
                nomeAlunoFiltro = logadoTrimmed;
                if (alunoTempIdFiltro == null) {
                    alunoTempIdFiltro = resolveUserPublicIdByUsername(nomeAlunoFiltro).orElse(null);
                }
            }

            if (logadoEhUuid && nomeAlunoFiltro == null) {
                nomeAlunoFiltro = resolveUsernameByPublicId(alunoTempIdFiltro).orElse(null);
            }

            entidadePage = repository.findForAluno(nomeAlunoFiltro, alunoTempIdFiltro, estadoPlano, pageable);
        }

        List<PlanoResponseDTO> dtoList = entidadePage.getContent()
                .stream()
                .map(this::toEnrichedResponse)
                .collect(Collectors.toCollection(ArrayList::new));

        assert pageable != null;
        return new PageImpl<>(dtoList, pageable, entidadePage.getTotalElements());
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
                            "SELECT CAST(public_id AS varchar) FROM auth.tb_users WHERE username = :username LIMIT 1"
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

    private Optional<String> resolveUsernameByPublicId(String publicId) {
        if (publicId == null || publicId.isBlank()) {
            return Optional.empty();
        }
        try {
            List<?> rows = entityManager.createNativeQuery(
                            "SELECT username FROM auth.tb_users WHERE CAST(public_id AS varchar) = :publicId LIMIT 1"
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
    public void changeOfProgress(String planId, String username, String newStatus) {
        Plano plano = repository.findById(UUID.fromString(planId))
                .orElseThrow(() -> new RuntimeException("Plano não encontrado"));

        if (plano.getEstadoPedido() == EstadoPedido.PENDENTE) {
            plano.setEspecialista(username);
            repository.save(plano);
            log.info("[changeOfProgress] Plano {} associado a '{}' (estado mantido em {})",
                    planId, username, plano.getEstadoPedido());
        }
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

        int duracao = Math.max(1, meses);
        LocalDate baseInicio = (plano.getDataFim() != null && plano.getDataFim().isAfter(LocalDate.now()))
                ? plano.getDataFim()
                : LocalDate.now();

        plano.setDataInicio(LocalDate.now());
        plano.setDataFim(baseInicio.plusMonths(duracao));
        plano.setDataFechado(null);
        plano.setEstadoPlano(EstadoPlano.ATIVO);
        plano.setEstadoPedido(EstadoPedido.FINALIZADO);

        Plano salvo = repository.save(plano);
        log.info("[reativarPlanoAposPagamento] Plano reativado | id={} | aluno='{}' | validoAte={}",
                salvo.getId(), salvo.getNomeAluno(), salvo.getDataFim());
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

        for (Plano plano : todos) {
            if (plano.getDataFim() == null || plano.isFechado()) continue;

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