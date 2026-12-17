package com.aneto.registo_horas_service.faturas.modelos;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(schema = "registos", name = "faturas_documento")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DocumentoFatura {
    @Id private UUID id;
    private UUID empresaId;
    private UUID importacaoId;
    private int ordem;
    private String tipo;
    private int paginas;
    private int tamanho;
    private String sha256;
    private String chave;
    private boolean arquivado;
    private boolean definitivo;
    private Instant retiradoEm;
    private Instant limparApos;

    public DocumentoFatura(UUID empresaId, UUID importacaoId, int ordem, String tipo,
                          int paginas, int tamanho, String sha256) {
        this.id = UUID.randomUUID();
        this.empresaId = empresaId;
        this.importacaoId = importacaoId;
        this.ordem = ordem;
        this.tipo = tipo;
        this.paginas = paginas;
        this.tamanho = tamanho;
        this.sha256 = sha256;
        this.chave = empresaId + "/" + UUID.randomUUID();
    }

    public void arquivar() { arquivado = true; }
    public void confirmar() { definitivo = true; }
    public void arquivoIncompleto() { arquivado = false; }

    public void retirar(Instant limparApos) {
        if (definitivo) throw new IllegalStateException("Um documento definitivo não pode ser retirado.");
        retiradoEm = Instant.now();
        this.limparApos = limparApos;
    }

    public void ativarSubstituto() {
        if (limparApos == null) throw new IllegalStateException("Substituição indisponível.");
        arquivado = true;
        retiradoEm = null;
        limparApos = null;
    }

    public void concluirLimpeza() {
        arquivado = false;
        limparApos = null;
    }

    public void adiarLimpeza(Instant instante) { limparApos = instante; }
}
