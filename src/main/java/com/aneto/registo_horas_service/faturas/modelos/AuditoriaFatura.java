package com.aneto.registo_horas_service.faturas.modelos;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(schema = "registos", name = "faturas_auditoria")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuditoriaFatura {
    public enum Acao { IMPORTADA, ARQUIVO_INCOMPLETO, EM_REVISAO, CONFIRMADA, DOWNLOAD_AUTORIZADO,
        CATEGORIA_ALTERADA, ELIMINADA, DOCUMENTO_SUBSTITUIDO }

    @Id private UUID id;
    private UUID empresaId;
    private UUID importacaoId;
    private UUID documentoId;
    private UUID autor;
    private Instant ocorridaEm;
    @Enumerated(EnumType.STRING) private Acao acao;

    public AuditoriaFatura(UUID empresaId, UUID importacaoId, UUID documentoId, UUID autor, Acao acao) {
        this.id = UUID.randomUUID();
        this.empresaId = empresaId;
        this.importacaoId = importacaoId;
        this.documentoId = documentoId;
        this.autor = autor;
        this.ocorridaEm = Instant.now();
        this.acao = acao;
    }
}
