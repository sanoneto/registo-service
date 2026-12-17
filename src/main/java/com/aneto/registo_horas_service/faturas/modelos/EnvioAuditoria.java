package com.aneto.registo_horas_service.faturas.modelos;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.*;
import java.util.UUID;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(schema = "registos", name = "faturas_envio_auditoria")
@Getter
@Setter
public class EnvioAuditoria {
    @Id private UUID id;
    private UUID empresaId;
    private UUID envioId;
    private UUID destinatarioId;
    private UUID autor;
    private String acao;
    private Instant momento;
    @JdbcTypeCode(SqlTypes.JSON) private Map<String, String> dados;

}
