package com.aneto.registo_horas_service.planos.service;


import com.aneto.registo_horas_service.planos.dto.request.PlanoRequestDTO;
import com.aneto.registo_horas_service.planos.dto.response.PlanoResponseDTO;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PlanoService {
    boolean eligibleAssociationClient(UUID clientId);
    boolean eligibleSpecialist(UUID actor);
    Optional<String> historicalTraining(UUID reader, UUID id);
    boolean claimOpenRequest(UUID id, UUID actor);
    boolean commercialAccessBlocked(String planId);
    PlanoResponseDTO createPlano(PlanoRequestDTO request);

    boolean legacyRead(UUID id, boolean specialist, String principal);
    PlanoResponseDTO getByPlanoById(UUID id);

    void deletePlano(UUID id, String specialist);

    Page<PlanoResponseDTO> listAllOrName(String nomeAluno, String estadoPlanoStr, Pageable pageable, boolean admin, boolean specialist, String principal);

    boolean initialAssessmentAvailable(String owner, String specialist);
    boolean canPrescribeFor(String owner, String specialist);

    Optional<PlanoResponseDTO> findAtivoAndConcluidoByUsername(String username);

    Optional<String> resolveUserPublicIdByUsername(String username);
    Optional<String> resolveUsernameByPublicId(String publicId);
    PlanoResponseDTO lockPlanForUpdate(UUID id);
    void markReviewedRevisionPending(UUID id);

    void updatePlano(String uuid, PlanoRequestDTO requestDTO);



    void prepararNovoPlanoAtivo(String username);

    Optional<PlanoResponseDTO> findAtivoAndConcluidoByAlunoTempId(String alunoTempId);

    void prepararNovoPlanoAtivoPorAlunoTempId(String alunoTempId);

    PlanoResponseDTO reativarPlanoAposPagamento(UUID planId, int meses);
}
