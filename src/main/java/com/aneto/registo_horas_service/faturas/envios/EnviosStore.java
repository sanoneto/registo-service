package com.aneto.registo_horas_service.faturas.envios;

import com.aneto.registo_horas_service.faturas.modelos.*;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.*;

@Repository
@RequiredArgsConstructor
class EnviosStore {
    private final EntityManager em;

    void inserir(Object entidade) { em.persist(entidade); }

    void sincronizar() { em.flush(); }

    void revogarDestinatario(UUID empresa, UUID id, Instant agora) {
        em.createQuery("""
                update EnvioConvite c set c.revogadoEm=:a,c.sessaoHash=null,c.desafioHash=null
                where c.empresaId=:e and c.destinatarioId=:id and c.revogadoEm is null
                """).setParameter("a", agora).setParameter("e", empresa).setParameter("id", id).executeUpdate();
    }

    EnvioConfiguracao config(UUID empresa) { return em.find(EnvioConfiguracao.class, empresa); }

    EnvioConfiguracao atualizarConfig(UUID empresa) {
        EnvioConfiguracao configuracao = config(empresa);
        if (configuracao != null) em.refresh(configuracao);
        return configuracao;
    }

    List<EnvioConfiguracao> automaticas() {
        return em.createQuery("select c from EnvioConfiguracao c where c.automatico = true order by c.empresaId", EnvioConfiguracao.class).getResultList();
    }

    List<EnvioDestinatario> destinatarios(UUID empresa) {
        return em.createQuery("select d from EnvioDestinatario d where d.empresaId=:e and d.ativo=true order by d.principal desc, d.nome, d.id",
                EnvioDestinatario.class).setParameter("e", empresa).getResultList();
    }

    Optional<EnvioDestinatario> destinatarioPorEmail(UUID empresa, String email) {
        return em.createQuery("select d from EnvioDestinatario d where d.empresaId=:e and d.email=:email", EnvioDestinatario.class)
                .setParameter("e", empresa).setParameter("email", email).setMaxResults(1).getResultList().stream().findFirst();
    }

    EnvioDestinatario destinatario(UUID empresa, UUID id, boolean bloquear) {
        var query = em.createQuery("select d from EnvioDestinatario d where d.empresaId=:e and d.id=:id", EnvioDestinatario.class)
                .setParameter("e", empresa).setParameter("id", id);
        if (bloquear) query.setLockMode(LockModeType.PESSIMISTIC_WRITE);
        return query.setMaxResults(1).getResultList().stream().findFirst().orElse(null);
    }

    EnvioContabilista envio(UUID empresa, UUID id, boolean bloquear) {
        var query = em.createQuery("select s from EnvioContabilista s where s.empresaId=:e and s.id=:id", EnvioContabilista.class)
                .setParameter("e", empresa).setParameter("id", id);
        if (bloquear) query.setLockMode(LockModeType.PESSIMISTIC_WRITE);
        return query.setMaxResults(1).getResultList().stream().findFirst().orElse(null);
    }

    boolean existeAutomatico(UUID empresa, String chave) {
        return !em.createQuery("select s.id from EnvioContabilista s where s.empresaId=:e and s.chaveAutomatica=:c", UUID.class)
                .setParameter("e", empresa).setParameter("c", chave).setMaxResults(1).getResultList().isEmpty();
    }

    List<EnvioContabilista> historico(UUID empresa, int pagina) {
        return em.createQuery("select s from EnvioContabilista s where s.empresaId=:e order by s.criadoEm desc, s.id desc",
                EnvioContabilista.class).setParameter("e", empresa).setFirstResult(pagina * 50).setMaxResults(50).getResultList();
    }

    @SuppressWarnings("unchecked")
    List<EnvioContabilista> preparar(int maximo) {
        return em.createNativeQuery("""
                select * from registos.faturas_envio where estado='PREPARACAO'
                order by criado_em, id limit :m for update skip locked
                """, EnvioContabilista.class).setParameter("m", maximo).getResultList();
    }

    long quantidadeFaturas(UUID empresa, UUID envio) {
        return em.createQuery("select count(i) from EnvioFaturaItem i where i.empresaId=:e and i.envioId=:s", Long.class)
                .setParameter("e", empresa).setParameter("s", envio).getSingleResult();
    }

    int quantidadeOriginais(UUID empresa, UUID exportacao) {
        Number quantidade = (Number) em.createNativeQuery("""
                select coalesce(sum(jsonb_array_length(snapshot->'originais')),0)
                from registos.faturas_exportacao_item where empresa_id=:empresa and exportacao_id=:exportacao
                """).setParameter("empresa", empresa).setParameter("exportacao", exportacao).getSingleResult();
        return Math.toIntExact(quantidade.longValue());
    }

    List<EnvioFaturaItem> faturasDoEnvio(UUID empresa, UUID envio) {
        return em.createQuery("select i from EnvioFaturaItem i where i.empresaId=:e and i.envioId=:s order by i.faturaId", EnvioFaturaItem.class)
                .setParameter("e", empresa).setParameter("s", envio).getResultList();
    }

    List<EnvioFaturaItem> enviosDasFaturas(UUID empresa, Collection<UUID> faturas) {
        if (faturas.isEmpty()) return List.of();
        return em.createQuery("""
                select i from EnvioFaturaItem i, EnvioContabilista s
                where i.empresaId=:e and i.faturaId in :ids and s.empresaId=i.empresaId and s.id=i.envioId
                  and s.estado <> 'FALHA_PREPARACAO'
                """, EnvioFaturaItem.class).setParameter("e", empresa).setParameter("ids", faturas).getResultList();
    }

    List<EnvioConvite> convites(UUID empresa, Collection<UUID> envios) {
        if (envios.isEmpty()) return List.of();
        return em.createQuery("select c from EnvioConvite c where c.empresaId=:e and c.envioId in :ids order by c.email, c.id", EnvioConvite.class)
                .setParameter("e", empresa).setParameter("ids", envios).getResultList();
    }

    EnvioConvite convite(UUID id, boolean bloquear) {
        return em.find(EnvioConvite.class, id, bloquear ? LockModeType.PESSIMISTIC_WRITE : LockModeType.NONE);
    }

    List<EnvioAuditoria> configuracoesAlteradas(UUID empresa, int pagina) {
        return em.createQuery("""
                select a from EnvioAuditoria a where a.empresaId=:e and a.envioId is null
                order by a.momento desc, a.id desc
                """, EnvioAuditoria.class).setParameter("e", empresa).setFirstResult(pagina * 50).setMaxResults(50).getResultList();
    }

    EnvioOutbox email(UUID id, boolean bloquear) {
        return em.find(EnvioOutbox.class, id, bloquear ? LockModeType.PESSIMISTIC_WRITE : LockModeType.NONE);
    }

    List<EnvioOutbox> emails(UUID empresa, Collection<UUID> ids) {
        return ids.isEmpty() ? List.of() : em.createQuery("select m from EnvioOutbox m where m.empresaId=:e and m.id in :ids", EnvioOutbox.class)
                .setParameter("e", empresa).setParameter("ids", ids).getResultList();
    }

    @SuppressWarnings("unchecked")
    List<EnvioOutbox> publicadosPendentes(Instant agora, int maximo) {
        return em.createNativeQuery("""
                select * from registos.faturas_envio_outbox where estado='PENDENTE' and proxima_em <= :agora
                order by proxima_em,id limit :m for update skip locked
                """, EnvioOutbox.class).setParameter("agora", agora).setParameter("m", maximo).getResultList();
    }

    int marcarIncertos(Instant antes) {
        return em.createQuery("""
                update EnvioOutbox m set m.estado=:estado, m.erro='SEM_CONFIRMACAO'
                where m.estado=:enviando and m.iniciadoEm < :antes
                """).setParameter("estado", EnvioOutbox.Estado.INCERTO).setParameter("enviando", EnvioOutbox.Estado.A_ENVIAR)
                .setParameter("antes", antes).executeUpdate();
    }

    EnvioOutbox porPrestador(String id) {
        return em.createQuery("select m from EnvioOutbox m where m.prestadorId=:id", EnvioOutbox.class)
                .setParameter("id", id).setLockMode(LockModeType.PESSIMISTIC_WRITE).setMaxResults(1).getResultList().stream().findFirst().orElse(null);
    }

    void receberEvento(String id, String prestador, String tipo, Instant momento, Instant agora) {
        em.createNativeQuery("""
                insert into registos.faturas_envio_evento(id,prestador_id,tipo,momento,chegada)
                values(:id,:p,:tipo,:m,:a) on conflict(id) do nothing
                """).setParameter("id", id).setParameter("p", prestador).setParameter("tipo", tipo)
                .setParameter("m", momento).setParameter("a", agora).executeUpdate();
    }

    List<EnvioEventoPrestador> eventos(String prestador) {
        return em.createQuery("select v from EnvioEventoPrestador v where v.prestadorId=:p order by v.momento, v.id",
                EnvioEventoPrestador.class).setParameter("p", prestador).getResultList();
    }
}
