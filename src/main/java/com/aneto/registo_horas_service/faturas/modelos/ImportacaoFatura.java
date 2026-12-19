package com.aneto.registo_horas_service.faturas.modelos;

import com.aneto.registo_horas_service.faturas.dto.ExtracaoFiscal;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(schema = "registos", name = "faturas_importacao")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ImportacaoFatura {
    public enum Estado { PENDENTE_ARQUIVO, ARQUIVO_INCOMPLETO, EM_REVISAO, CONFIRMADA, ELIMINADA }

    @Id private UUID id;
    private UUID empresaId;
    private UUID autor;
    private Instant criadaEm;
    @Enumerated(EnumType.STRING) private Estado estado;
    private UUID faturaId;
    @JdbcTypeCode(SqlTypes.JSON) private ExtracaoFiscal extracao;

    public ImportacaoFatura(UUID empresaId, UUID autor, ExtracaoFiscal extracao) {
        this.id = UUID.randomUUID();
        this.empresaId = empresaId;
        this.autor = autor;
        this.criadaEm = Instant.now();
        this.estado = Estado.PENDENTE_ARQUIVO;
        this.extracao = extracao;
    }

    public void arquivoIncompleto() {
        estado = Estado.ARQUIVO_INCOMPLETO;
    }

    public void rever(ExtracaoFiscal novaExtracao) {
        estado = Estado.EM_REVISAO;
        extracao = novaExtracao;
    }

    public void prepararSubstituicao(ExtracaoFiscal sugestao) {
        estado = Estado.PENDENTE_ARQUIVO;
        extracao = sugestao;
    }

    public void confirmar(UUID faturaId) {
        this.estado = Estado.CONFIRMADA;
        this.faturaId = faturaId;
    }

    public void eliminar() {
        estado = Estado.ELIMINADA;
        extracao = new ExtracaoFiscal(java.util.List.of(), java.util.List.of());
    }
}
