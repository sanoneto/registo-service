package com.aneto.registo_horas_service.planos.repository;

import com.aneto.registo_horas_service.planos.modelos.Treino;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TreinoRepository extends JpaRepository<Treino, Long> {

    long countByPlanoPagamentoId(Long planoPagamentoId);

    List<Treino> findByPlanoPagamentoIdOrderByIdAsc(Long planoPagamentoId);

    Page<Treino> findByNoSocioContainingIgnoreCaseOrPlanoPagamentoNomeSocioContainingIgnoreCase(
            String noSocio, String nomeSocio, Pageable pageable);

    // Fallback direto na tabela auth.tb_users caso o emailSocio não tenha sido preenchido no plano
    @Query(value = "SELECT u.email FROM auth.tb_users u WHERE u.numero_socio = :noSocio OR u.username = :noSocio LIMIT 1", nativeQuery = true)
    Optional<String> findEmailByNoSocioInAuth(@Param("noSocio") String noSocio);
}