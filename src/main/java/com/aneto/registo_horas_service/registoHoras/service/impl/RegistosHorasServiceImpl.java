// language: java
package com.aneto.registo_horas_service.registoHoras.service.impl;


import com.aneto.registo_horas_service.registoHoras.HoursScope;
import com.aneto.registo_horas_service.registoHoras.dto.request.RegisterRequest;
import com.aneto.registo_horas_service.registoHoras.dto.response.MonthlySummary;
import com.aneto.registo_horas_service.registoHoras.dto.response.PageResponse;
import com.aneto.registo_horas_service.registoHoras.dto.response.PerfilResponse;
import com.aneto.registo_horas_service.registoHoras.dto.response.RegisterResponse;
import com.aneto.registo_horas_service.registoHoras.mapper.RequestMapper;
import com.aneto.registo_horas_service.registoHoras.models.Enum.OperacaoAuditoria;
import com.aneto.registo_horas_service.registoHoras.models.RegistoHistorico;
import com.aneto.registo_horas_service.registoHoras.models.RegistosHoras;
import com.aneto.registo_horas_service.registoHoras.repository.RegistoHistoricoRepository;
import com.aneto.registo_horas_service.registoHoras.repository.RegistroHorasRepository;
import com.aneto.registo_horas_service.registoHoras.service.RegistosHorasService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RegistosHorasServiceImpl implements RegistosHorasService {

    private static final Logger log = LoggerFactory.getLogger(RegistosHorasServiceImpl.class);
    private final RegistroHorasRepository registroHorasRepository;
    private final RegistoHistoricoRepository registoHistoricoRepository;
    private final RequestMapper requestMapper;
    private final ObjectMapper objectMapper; // Jackson ou similar para JSON

    private final EntityManager entityManager;


    // 🔑 Injete a Query do YAML
    @Value("${app.queries.monthly-summary}")
    private String monthlySummaryQuery;

    private void checkInterval(String owner, String project, RegisterRequest request, UUID excluded) {
        if (request.horaEntrada() == null || request.horaSaida() == null
                || !request.horaSaida().isAfter(request.horaEntrada())) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST);
        }
        registroHorasRepository.lockOwner(owner);
        if (registroHorasRepository.duplicates(owner, project, request.dataRegisto(),
                request.horaEntrada(), request.horaSaida(), excluded) > 0) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT);
        }
    }

    @Override
    @Transactional
    public RegisterResponse submeterHoras(RegisterRequest request, String username) {
        checkInterval(username, request.projectName(), request, null);
        RegistosHoras registro = requestMapper.mapToRegisterHoras(request);

        // Atribui o username obtido do token
        registro.setUserName(username);

        // 1. Cálculo das Horas
        registro.setHorasTrabalhadas(calcularHoras(registro.getHoraEntrada(), registro.getHoraSaida()));

        RegistosHoras saved = registroHorasRepository.save(registro);
        return requestMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public List<RegisterResponse> submitWeek(List<RegisterRequest> entries, String username) {
        var days = new java.util.HashSet<java.time.LocalDate>();
        var monday = entries.get(0).dataRegisto().with(java.time.DayOfWeek.MONDAY);
        for (var entry : entries) {
            var date = entry.dataRegisto();
            if (!days.add(date) || !date.with(java.time.DayOfWeek.MONDAY).equals(monday)
                    || !entry.horaSaida().isAfter(entry.horaEntrada())) {
                throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST);
            }
        }
        return entries.stream().map(entry -> submeterHoras(entry, username)).toList();
    }

    private double calcularHoras(LocalTime entrada, LocalTime saida) {
        if (entrada == null || saida == null || saida.isBefore(entrada)) {
            return 0.0;
        }
        Duration duration = Duration.between(entrada, saida);

        // Calcula as horas em formato decimal
        double horasDecimais = duration.toMinutes() / 60.0;

        return horasDecimais;
    }

    @Override
    public List<RegisterResponse> findAllRegisteredHours() {
        Sort sortByDataRegisto = Sort.by(Sort.Direction.DESC, "dataRegisto");
        return registroHorasRepository.findAll(sortByDataRegisto).stream()
                .map(requestMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Override
    public List<RegisterResponse> buscarRegistrosPorUsuario(String username) {
        return registroHorasRepository.findByUserName(username).stream()
                .map(requestMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RegisterResponse atualizarRegistro(UUID publicId, RegisterRequest request, String username) throws Exception {
        RegistosHoras existing = registroHorasRepository.findByPublicId(publicId)
                .orElseThrow(() -> new RuntimeException("Registro não encontrado."));

        if (!HoursScope.current().permits(existing.getUserName()))
            throw new org.springframework.security.access.AccessDeniedException("Sem acesso ao registo");
        checkInterval(existing.getUserName(), existing.getProjectName(), request, publicId);
        String dadosAnteriores = objectMapper.writeValueAsString(existing);

        // Atualiza campos
        existing.setDataRegisto(request.dataRegisto());
        existing.setHoraEntrada(request.horaEntrada());
        existing.setHoraSaida(request.horaSaida());
        existing.setDescricao(request.descricao());
        existing.setHasAuditHistory(true);

        // 4. Salva a entrada no Histórico
        RegistoHistorico historico = RegistoHistorico.builder()
                .registoPublicId(String.valueOf(publicId))
                .operacao(OperacaoAuditoria.UPDATE)
                .dataAlteracao(LocalDateTime.now())
                .utilizadorAlteracao(username)
                .dadosAnterioresJson(dadosAnteriores)
                .build();

        registoHistoricoRepository.save(historico);

        // Recalcula horas
        existing.setHorasTrabalhadas(calcularHoras(existing.getHoraEntrada(), existing.getHoraSaida()));

        RegistosHoras updated = registroHorasRepository.save(existing);
        return requestMapper.toResponse(updated);
    }

    @Override
    public void deleteRegistry(UUID publicId) {
        RegistosHoras registro = registroHorasRepository.findByPublicId(publicId)
                .orElseThrow(() -> new RuntimeException("Registro não encontrado."));
        registroHorasRepository.delete(registro);
    }

    @Override
    public double getTotalHorasPorUsuarioProjrct(String username, String project_name) {
        Optional<Double> total = registroHorasRepository.findSumHorasTrabalhadasByProjectName(username, project_name);
        return total.orElse(0.0);

    }

    @Override
    @Transactional(readOnly = true)
    public List<PerfilResponse> findProfile(UUID accountId, String digest) {
        Query nativeQuery = entityManager.createNativeQuery(
                "SELECT * FROM registos.read_own_profile(:accountId, :digest)");
        nativeQuery.setParameter("accountId", accountId);
        nativeQuery.setParameter("digest", digest);

        @SuppressWarnings("unchecked")
        List<Object[]> results = nativeQuery.getResultList();

        return results.stream()
                .map(row -> {
                    Double requiredHours = (row[3] instanceof Number n) ? n.doubleValue() : 0.0;
                    Double totalHorasDouble = (row[4] instanceof Number n) ? n.doubleValue() : 0.0;
                    String publicId = (row[6] != null) ? row[6].toString() : null;
                    boolean mfaEnabled = row[8] != null && (
                            row[8] instanceof Boolean b ? b : Boolean.parseBoolean(row[8].toString())
                    );

                    return new PerfilResponse(
                            row[0].toString(), // username
                            row[1] != null ? row[1].toString() : "Sem Projeto", // project_name
                            row[2] != null ? row[2].toString() : null, // email
                            requiredHours,                             // required_hours
                            totalHorasDouble,                          // Total_horas_trabalhadas
                            row[5] != null ? row[5].toString() : null, // profile_picture_url
                            publicId,                                  // public_id
                            row[7] != null ? row[7].toString() : null, // telegram_chat_id
                            mfaEnabled                                 // mfa_enabled
                    );
                })
                .collect(Collectors.toList());
    }

    /**
     * Exemplo para o MonthlySummary (Query sem parâmetros)
     */
    @Transactional(readOnly = true)
    public List<MonthlySummary> findMonthlySummary(String username) {

        // O username pode ser null para indicar "todos", conforme a lógica SQL.
        // Se o cliente passar uma string vazia (""), converta para null ou "all" para padronização.
        String userToFilter = (username != null && !username.trim().isEmpty()) ? username.trim() : "all";

        // OBS: O 'monthlySummaryQuery' DEVE conter a lógica condicional "WHERE :username IS NULL OR :username = 'all' OR rh.username = :username"
        Query nativeQuery = entityManager.createNativeQuery(monthlySummaryQuery);

        nativeQuery.setParameter("username", userToFilter);

        // 3. Obtém o resultado
        @SuppressWarnings("unchecked")
        List<Object[]> results = nativeQuery.getResultList();

        // 4. Mapeamento do resultado para o objeto MonthlySummary
        return results.stream()
                .map(row -> new MonthlySummary(
                        (String) row[0], // mes_e_ano
                        ((Number) row[1]).doubleValue()  // total_horas_trabalhadas
                ))
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<RegisterResponse> findAllRegisteredHoursUserProjectName(String name, String projectName, Pageable pageable) {
        log.debug("Buscando registros paginados do usuário: {} - Página: {}, Tamanho: {}",
                name, pageable.getPageNumber(), pageable.getPageSize());
        Page<RegistosHoras> page;
        if (projectName.equals("all")) {
            page = registroHorasRepository.findByUserName(name, pageable);
        } else {
            page = registroHorasRepository.findByUserNameAndProjectName(name, projectName, pageable);
        }
        List<RegisterResponse> content = requestMapper.mapToListRegisterResponse(page.getContent());

        log.info("Encontrados {} registros para o usuário {} na página {} de {}",
                page.getNumberOfElements(), name, page.getNumber(), page.getTotalPages());

        return PageResponse.of(
                content,
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.isFirst(),
                page.isLast()

        );
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<RegisterResponse> findAllRegisteredHoursPageProjectName(String projectName, Pageable pageable) {
        log.debug("Buscando registros paginados - Página: {}, Tamanho: {}",
                pageable.getPageNumber(), pageable.getPageSize());
        Page<RegistosHoras> page;
        if (projectName.equals("all")) {
            page = registroHorasRepository.findAll(pageable);
        } else {
            page = registroHorasRepository.findByProjectName(projectName, pageable);
        }
        List<RegisterResponse> content = requestMapper.mapToListRegisterResponse(page.getContent());

        log.info("Encontrados {} registros na página {} de {}",
                page.getNumberOfElements(), page.getNumber(), page.getTotalPages());

        return PageResponse.of(
                content,
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.isFirst(),
                page.isLast()
        );
    }


}

