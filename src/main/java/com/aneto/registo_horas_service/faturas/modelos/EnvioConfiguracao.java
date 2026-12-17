package com.aneto.registo_horas_service.faturas.modelos;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.*;
import java.util.UUID;
import java.util.List;
import com.aneto.registo_horas_service.faturas.exportacao.FormatoExportacao;
import com.aneto.registo_horas_service.faturas.envios.CalendarioContabilistico.Periodicidade;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(schema = "registos", name = "faturas_envio_config")
@Getter
@Setter
public class EnvioConfiguracao {
    @Id private UUID empresaId;
    private UUID autor;
    @Enumerated(EnumType.STRING) private Periodicidade periodicidade;
    private int dia;
    @JdbcTypeCode(SqlTypes.JSON) private List<FormatoExportacao> formatos;
    private boolean aprovacaoManual;
    private boolean automatico;

}
