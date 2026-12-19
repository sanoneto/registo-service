package com.aneto.registo_horas_service.faturas.modelos;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.*;
import java.util.UUID;
import java.util.List;
import java.util.Map;
import com.aneto.registo_horas_service.faturas.exportacao.FormatoExportacao;
import com.aneto.registo_horas_service.faturas.consulta.FaturaConsultada;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(schema = "registos", name = "faturas_envio")
@Getter
@Setter
public class EnvioContabilista {
    @Id private UUID id;
    private UUID empresaId;
    private UUID autor;
    private UUID reenvioDe;
    private LocalDate inicio;
    private LocalDate fim;
    private Instant criadoEm;
    private Instant aprovadoEm;
    private String chaveAutomatica;
    private String tipo;
    @Enumerated(EnumType.STRING) private Estado estado;
    @JdbcTypeCode(SqlTypes.JSON) private Map<FormatoExportacao, UUID> relatorios;
    @JdbcTypeCode(SqlTypes.JSON) private List<FaturaConsultada.Total> totais;
    private int quantidadeOriginais;

    public enum Estado { AGUARDA_APROVACAO, PREPARACAO, EM_ENVIO, FALHA_PREPARACAO, REVOGADO }
}
