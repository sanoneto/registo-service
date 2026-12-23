package com.aneto.registo_horas_service.registoHoras.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.aneto.registo_horas_service.registoHoras.models.OrcamentoMensalEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OrcamentoMensalRepository extends JpaRepository<OrcamentoMensalEntity, Long> {

    @Query(value = "select 1 from pg_advisory_xact_lock(hashtextextended(:userId, 79041))", nativeQuery = true)
    int bloquearEscritasDoTitular(String userId);

    Optional<OrcamentoMensalEntity> findByUserPublicIdAndMesReferencia(
            UUID userPublicId,
            String mesReferencia
    );

    List<OrcamentoMensalEntity> findAllByUserPublicIdOrderByMesReferenciaDesc(
            UUID userPublicId
    );

    @Query(value = """
        SELECT cast(jsonb_build_object('id',id,'at',capturada,'data',snapshot-'requestHash') AS text)
        FROM registos.orcamento_versoes WHERE titular=:owner AND mes=:month
        ORDER BY capturada DESC,id DESC LIMIT 10 OFFSET :start
        """, nativeQuery = true)
    List<String> history(UUID owner, String month, int start);

    @Query(value = """
        SELECT cast(snapshot AS text) FROM registos.orcamento_versoes
        WHERE titular=:owner AND mes=:month AND id=:id
        """, nativeQuery = true)
    Optional<String> previous(UUID owner, String month, UUID id);

    @Query(value = """
        SELECT cast(jsonb_build_object('nif',nif,'category',categoria,'revision',revisao) AS text)
        FROM registos.orcamento_preferencias_nif WHERE titular=:owner ORDER BY nif
        """, nativeQuery = true)
    List<String> preferences(UUID owner);

    @org.springframework.data.jpa.repository.Modifying
    @Query(value = """
        INSERT INTO registos.orcamento_preferencias_nif AS p(titular,nif,categoria)
        SELECT :owner,:nif,:category WHERE cast(:expected AS uuid) IS NULL
          OR EXISTS(SELECT 1 FROM registos.orcamento_preferencias_nif
                    WHERE titular=:owner AND nif=:nif AND revisao=:expected)
        ON CONFLICT(titular,nif) DO UPDATE SET categoria=excluded.categoria,revisao=gen_random_uuid()
        WHERE p.revisao=:expected AND p.categoria IS DISTINCT FROM excluded.categoria
        """, nativeQuery = true)
    int prefer(UUID owner, String nif, String category, UUID expected);

    @Query(value = """
        SELECT cast(jsonb_build_object('nif',c.nif,'name',c.nome,'category',c.categoria,
            'active',c.ativo,'revision',c.revisao,'source',CASE WHEN :admin THEN f.fonte END) AS text)
        FROM registos.orcamento_catalogo_nif c JOIN registos.orcamento_catalogo_fontes f ON f.revisao=c.revisao
        WHERE c.ativo OR :admin ORDER BY c.nome,c.nif
        """, nativeQuery = true)
    List<String> catalogue(boolean admin);

    @org.springframework.data.jpa.repository.Modifying
    @Query(value = """
        WITH saved AS (
          INSERT INTO registos.orcamento_catalogo_nif AS c(nif,nome,categoria,ativo)
          SELECT :nif,:name,:category,:active WHERE cast(:expected AS uuid) IS NULL
            OR EXISTS(SELECT 1 FROM registos.orcamento_catalogo_nif WHERE nif=:nif AND revisao=:expected)
          ON CONFLICT(nif) DO UPDATE SET nome=excluded.nome,categoria=excluded.categoria,
            ativo=excluded.ativo,revisao=gen_random_uuid() WHERE c.revisao=:expected
          RETURNING revisao,nif,nome,categoria,ativo
        )
        INSERT INTO registos.orcamento_catalogo_fontes(revisao,nif,nome,categoria,ativo,fonte,responsavel)
        SELECT revisao,nif,nome,categoria,ativo,:source,:owner FROM saved
        """, nativeQuery = true)
    int publish(UUID owner, String nif, String name, String category, boolean active, String source, UUID expected);

}
