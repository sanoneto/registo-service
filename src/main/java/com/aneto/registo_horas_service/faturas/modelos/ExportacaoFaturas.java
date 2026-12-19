package com.aneto.registo_horas_service.faturas.modelos;

import com.aneto.registo_horas_service.faturas.consulta.FiltroFaturas;
import com.aneto.registo_horas_service.faturas.exportacao.*;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(schema = "registos", name = "faturas_exportacao")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ExportacaoFaturas {
    public enum Estado { PENDENTE, A_PROCESSAR, DISPONIVEL, FALHOU, EXPIRADA }

    @Id private UUID id;
    private UUID empresaId;
    private UUID autor;
    private String empresaNome;
    private String empresaNif;
    @Enumerated(EnumType.STRING) private FormatoExportacao formato;
    @Enumerated(EnumType.STRING) private Estado estado;
    @JdbcTypeCode(SqlTypes.JSON) private FiltroFaturas filtro;
    @JdbcTypeCode(SqlTypes.JSON) private OpcoesCsv csv;
    private int quantidade;
    private Instant criadaEm;
    private Instant geradaEm;
    private Instant expiraEm;
    private Instant reservaAte;
    private UUID reserva;
    private int tentativas;
    private String chave;
    private String erro;

    public ExportacaoFaturas(Empresa empresa, UUID autor, FormatoExportacao formato, FiltroFaturas filtro,
                             OpcoesCsv csv, int quantidade, Instant agora) {
        this.id = UUID.randomUUID();
        this.empresaId = empresa.getId();
        this.empresaNome = empresa.getDenominacao();
        this.empresaNif = empresa.getNif();
        this.autor = autor;
        this.formato = formato;
        this.filtro = filtro;
        this.csv = csv;
        this.quantidade = quantidade;
        this.criadaEm = agora;
        this.estado = Estado.PENDENTE;
    }

    public UUID reservar(Instant ate) {
        estado = Estado.A_PROCESSAR;
        reserva = UUID.randomUUID();
        reservaAte = ate;
        tentativas++;
        return reserva;
    }

    public boolean reservadaPor(UUID token) {
        return estado == Estado.A_PROCESSAR && token.equals(reserva);
    }

    public void concluir(String objeto, Instant gerada, Instant expira) {
        estado = Estado.DISPONIVEL;
        chave = objeto;
        geradaEm = gerada;
        expiraEm = expira;
        reserva = null;
        reservaAte = null;
    }

    public void falhar(String codigo) {
        estado = Estado.FALHOU;
        erro = codigo;
        reserva = null;
        reservaAte = null;
    }

    public Estado estadoEm(Instant agora) {
        return estado == Estado.DISPONIVEL && !agora.isBefore(expiraEm) ? Estado.EXPIRADA : estado;
    }
}
