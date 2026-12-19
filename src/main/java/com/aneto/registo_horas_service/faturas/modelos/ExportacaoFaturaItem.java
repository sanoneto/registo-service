package com.aneto.registo_horas_service.faturas.modelos;

import com.aneto.registo_horas_service.faturas.exportacao.LoteContabilistico;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.UUID;

@Entity
@Table(schema = "registos", name = "faturas_exportacao_item")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ExportacaoFaturaItem {
    @Id private UUID id;
    private UUID empresaId;
    private UUID exportacaoId;
    private UUID faturaId;
    private int ordem;
    @JdbcTypeCode(SqlTypes.JSON) private LoteContabilistico.Item snapshot;

    public ExportacaoFaturaItem(UUID empresaId, UUID exportacaoId, int ordem, LoteContabilistico.Item snapshot) {
        this.id = UUID.randomUUID();
        this.empresaId = empresaId;
        this.exportacaoId = exportacaoId;
        this.faturaId = snapshot.fatura().id();
        this.ordem = ordem;
        this.snapshot = snapshot;
    }
}
