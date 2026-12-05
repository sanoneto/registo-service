package com.aneto.registo_horas_service.planos.repository;


import com.aneto.registo_horas_service.planos.enums.EstadoPedido;
import com.aneto.registo_horas_service.planos.enums.EstadoPlano;
import com.aneto.registo_horas_service.planos.modelos.Plano;
import jakarta.transaction.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
@Repository
public interface PlanoRepository extends JpaRepository<Plano, UUID> {

    // Esta query é mais segura para lidar com valores nulos ou vazios
    @Query("SELECT p FROM Plano p WHERE (:nome IS NULL OR :nome = '' OR LOWER(p.nomeAluno) LIKE LOWER(CONCAT('%', :nome, '%')))")
    Page<Plano> findByNomeCustom(@Param("nome") String nome, Pageable pageable);

    Optional<Plano> findByNomeAlunoContainingAndEstadoPlanoAndEstadoPedido(
            String nomeAluno,
            EstadoPlano estadoPlano,
            EstadoPedido estadoPedido
    );
    Page<Plano> findByNomeAlunoContainingIgnoreCase(String nomeAluno, Pageable pageable);

    List<Plano>  findByNomeAlunoAndEstadoPlano (String username, EstadoPlano estadoPlano);
    @Query("SELECT p FROM Plano p WHERE (p.especialista = :nome " +
            "OR p.especialista IS NULL " +
            "OR p.especialista = '' " +
            "OR p.especialista = 'Sem Especialista') " +
            "AND (:nomeAluno IS NULL OR :nomeAluno = '' OR LOWER(p.nomeAluno) LIKE LOWER(CONCAT('%', :nomeAluno, '%')))")
    Page<Plano> findForEspecialista(@Param("nome") String nome, @Param("nomeAluno") String nomeAluno, Pageable pageable);


    @Query("SELECT p FROM Plano p WHERE p.nomeAluno = :nome")
    Page<Plano>  findForEstagiario(@Param("nome") String nome, Pageable pageable);


    @Modifying
    @Transactional
    @Query("UPDATE Plano p SET p.estadoPlano = 'INATIVO',  p.estadoPedido= 'FECHADO'" +
            "WHERE p.nomeAluno = :username AND p.estadoPlano = 'ATIVO'")
    void inativarPlanosAtivosPorAluno(@Param("username") String username);

    /*  3 novos metodo para adicionar o estado doplano   */

    Page<Plano> findByNomeAlunoContainingIgnoreCaseAndEstadoPlano(
            String nomeAluno, EstadoPlano estadoPlano, Pageable pageable);

    Page<Plano> findByEstadoPlano(EstadoPlano estadoPlano, Pageable pageable);

    @Query("SELECT p FROM Plano p WHERE (p.especialista = :nome " +
            "OR p.especialista IS NULL " +
            "OR p.especialista = '' " +
            "OR p.especialista = 'Sem Especialista') " +
            "AND p.estadoPlano = :estadoPlano " +
            "AND (:nomeAluno IS NULL OR :nomeAluno = '' OR LOWER(p.nomeAluno) LIKE LOWER(CONCAT('%', :nomeAluno, '%')))")
    Page<Plano> findForEspecialista(@Param("nome") String nome, @Param("estadoPlano") EstadoPlano estadoPlano, @Param("nomeAluno") String nomeAluno, Pageable pageable);

    @Query("SELECT p FROM Plano p WHERE p.nomeAluno = :nome AND p.estadoPlano = :estadoPlano")
    Page<Plano> findForEstagiario(@Param("nome") String nome, @Param("estadoPlano") EstadoPlano estadoPlano, Pageable pageable);

    // >>> NOVO: busca de plano ativo+concluído para aluno SEM conta, por alunoTempId
    Optional<Plano> findByAlunoTempIdAndEstadoPlanoAndEstadoPedido(
            String alunoTempId,
            EstadoPlano estadoPlano,
            EstadoPedido estadoPedido
    );

    // >>> NOVO: inativação de planos ativos para aluno SEM conta (por alunoTempId,
    // não por nomeAluno, para evitar colidir com outro aluno fictício de nome igual)
    @Modifying
    @Transactional
    @Query("UPDATE Plano p SET p.estadoPlano = 'INATIVO', p.estadoPedido = 'FECHADO' " +
            "WHERE p.alunoTempId = :alunoTempId AND p.estadoPlano = 'ATIVO'")
    void inativarPlanosAtivosPorAlunoTempId(@Param("alunoTempId") String alunoTempId);



}

