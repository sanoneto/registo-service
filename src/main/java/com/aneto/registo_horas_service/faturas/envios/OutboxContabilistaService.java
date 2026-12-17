package com.aneto.registo_horas_service.faturas.envios;

import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import com.aneto.registo_horas_service.faturas.modelos.*;
import com.aneto.registo_horas_service.faturas.repository.EmpresaRepository;
import com.aneto.registo_horas_service.faturas.service.EmpresaService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

import static com.aneto.registo_horas_service.faturas.modelos.EnvioOutbox.Estado.*;
import static com.aneto.registo_horas_service.faturas.modelos.EnvioOutbox.Tipo.*;
import static com.aneto.registo_horas_service.faturas.modelos.PermissaoEmpresa.GERIR_MEMBROS;

@Service
@RequiredArgsConstructor
public class OutboxContabilistaService {
    public static final String EXCHANGE = "proact.faturas.email";
    public static final String ROTA = "faturas.entregar.v1";
    private static final Set<String> EVENTOS = Set.of("email.sent", "email.delivered", "email.bounced",
            "email.failed", "email.suppressed", "email.complained");
    private final EnviosStore store;
    private final EmpresaRepository empresaRepo;
    private final EmpresaService empresas;
    private final ConfiguracaoContabilistaService configuracao;
    private final ProvasContabilista provas;

    public record Envelope(UUID id, UUID reserva, String destinatario, String assunto, String texto, String ligacao) {
        @Override public String toString() { return "EnvelopeContabilista"; }
    }
    public record Resultado(UUID reserva, String estado, String prestadorId) {}
    public record Evento(String eventoId, String prestadorId, UUID mensagemId, String destinatario, String tipo, Instant momento) {
        @Override public String toString() { return "EventoContabilista"; }
    }
    public record Reconciliacao(boolean aceite, String prestadorId, String motivo) {}

    @Transactional
    public List<UUID> reservarPublicacoes(Instant agora) {
        store.marcarIncertos(agora.minus(Duration.ofMinutes(3)));
        var ids = new ArrayList<UUID>();
        for (var m : store.publicadosPendentes(agora, 30)) {
            if (m.getPublicacoes() >= 8 || !agora.isBefore(m.getExpiraEm())) {
                m.setEstado(FALHA);
                m.setErro("FILA_INDISPONIVEL");
            } else {
                m.setPublicacoes(m.getPublicacoes() + 1);
                m.setProximaEm(agora.plusSeconds(Math.min(600, 15L << (m.getPublicacoes() - 1))));
                ids.add(m.getId());
            }
        }
        return ids;
    }

    @Transactional
    public Optional<Envelope> reclamar(UUID id, Instant agora) {
        var m = store.email(id, true);
        if (m == null || m.getEstado() != PENDENTE || (m.getRepetirDepois() != null && agora.isBefore(m.getRepetirDepois()))) {
            return Optional.empty();
        }
        if (!agora.isBefore(m.getExpiraEm())) { cancelar(m, "MENSAGEM_EXPIRADA"); return Optional.empty(); }
        var d = store.destinatario(m.getEmpresaId(), m.getDestinatarioId(), false);
        if (d == null || !d.isAtivo()) { cancelar(m, "DESTINATARIO_INATIVO"); return Optional.empty(); }
        String empresa = empresaRepo.findById(m.getEmpresaId()).orElseThrow(ConfiguracaoContabilistaService::naoEncontrado).getDenominacao();
        String assunto;
        String texto;
        String link = null;
        switch (m.getTipo()) {
            case VERIFICACAO -> {
                if (!id.equals(d.getVerificacaoId()) || d.getVerificadoEm() != null) {
                    cancelar(m, "VERIFICACAO_SUBSTITUIDA");
                    return Optional.empty();
                }
                assunto = "ProAct | Confirmação de destinatário";
                texto = "Olá, " + d.getNome() + ".\n\n" + empresa + " indicou este endereço para receber documentação contabilística."
                        + "\nConfirme o endereço nesta ligação. O convite de verificação é temporário.";
                link = provas.link("verificar", provas.token("verificacao", id));
            }
            case CONVITE, CODIGO -> {
                var c = store.convite(m.getConviteId(), false);
                var envio = c == null ? null : store.envio(m.getEmpresaId(), c.getEnvioId(), false);
                if (c == null || c.getRevogadoEm() != null || c.getExpiraEm() == null || !agora.isBefore(c.getExpiraEm())
                        || envio == null || envio.getEstado() != EnvioContabilista.Estado.EM_ENVIO
                        || !EnvioContabilistaService.verificado(c, d)) {
                    cancelar(m, "CONVITE_INDISPONIVEL");
                    return Optional.empty();
                }
                if (m.getTipo() == CODIGO) {
                    if (!id.equals(c.getDesafioId()) || c.getDesafioHash() == null) { cancelar(m, "CODIGO_SUBSTITUIDO"); return Optional.empty(); }
                    assunto = "ProAct | Código de acesso contabilístico";
                    texto = "Olá, " + c.getNome() + ".\n\nO código para consultar a documentação de " + empresa + " é "
                            + provas.codigo(id) + ".\nO código é de utilização única e é válido por até 10 minutos. Não o partilhe.";
                } else {
                    if (!id.equals(c.getEntregaId()) || c.getTokenHash() == null) { cancelar(m, "CONVITE_INDISPONIVEL"); return Optional.empty(); }
                    assunto = "ProAct | Documentação contabilística " + envio.getInicio() + " a " + envio.getFim();
                    long quantidade = store.quantidadeFaturas(envio.getEmpresaId(), envio.getId());
                    var corpo = new StringBuilder("Olá, ").append(c.getNome()).append(".\n\n")
                            .append("A documentação contabilística de ").append(empresa).append(" está disponível para consulta.\n\n")
                            .append("Período: ").append(envio.getInicio()).append(" a ").append(envio.getFim()).append("\n")
                            .append("Faturas e notas: ").append(quantidade).append("\n")
                            .append("Ficheiros originais: ").append(envio.getQuantidadeOriginais()).append("\n");
                    for (var t : envio.getTotais()) corpo.append(t.moeda()).append(" — Sem IVA ").append(t.semIva().toPlainString())
                            .append(", IVA documentado ").append(t.iva().toPlainString()).append(", total ").append(t.comIva().toPlainString()).append("\n");
                    corpo.append("\nA dedutibilidade do IVA depende do enquadramento fiscal. A ligação é privada e temporária. ")
                            .append("Na página de acesso, peça um código para este endereço e confirme-o antes de descarregar.");
                    texto = corpo.toString();
                    link = provas.link("convite", provas.token("convite", c.getId()));
                }
            }
            default -> throw new IllegalStateException();
        }
        m.setEstado(A_ENVIAR);
        m.setRepetirDepois(null);
        m.setTentativas(m.getTentativas() + 1);
        m.setReserva(UUID.randomUUID());
        m.setIniciadoEm(agora);
        m.setErro(null);
        return Optional.of(new Envelope(id, m.getReserva(), d.getEmail(), assunto, texto, link));
    }

    @Transactional
    public void resultado(UUID id, Resultado resultado, Instant agora) {
        var m = store.email(id, true);
        if (m == null || resultado == null || resultado.reserva() == null || !resultado.reserva().equals(m.getReserva())) return;
        if (m.getEstado() != A_ENVIAR && m.getEstado() != INCERTO) return;
        switch (Objects.toString(resultado.estado(), "")) {
            case "ACEITE" -> {
                associarPrestador(m, resultado.prestadorId(), agora);
                aplicarEventos(m);
            }
            case "ADIAR" -> {
                if (m.getEstado() == A_ENVIAR && m.getTentativas() < 3 && agora.plusSeconds(60).isBefore(m.getExpiraEm())) {
                    m.setEstado(PENDENTE);
                    m.setRepetirDepois(agora.plusSeconds(60L * m.getTentativas()));
                    m.setProximaEm(m.getRepetirDepois());
                    m.setReserva(null);
                    m.setErro("PRESTADOR_LIMITOU");
                } else if (m.getEstado() == A_ENVIAR) {
                    m.setEstado(FALHA); m.setErro("PRESTADOR_LIMITOU");
                }
            }
            case "FALHA" -> { m.setEstado(FALHA); m.setErro("PRESTADOR_RECUSOU"); }
            default -> { m.setEstado(INCERTO); m.setErro("SEM_CONFIRMACAO"); }
        }
    }

    @Transactional
    public void evento(Evento evento, Instant agora) {
        if (evento == null || evento.eventoId() == null || !evento.eventoId().matches("[A-Za-z0-9_-]{1,120}")
                || !idPrestador(evento.prestadorId()) || !EVENTOS.contains(Objects.toString(evento.tipo(), ""))
                || evento.momento() == null || evento.momento().isAfter(agora.plus(Duration.ofMinutes(5)))) return;
        store.receberEvento(evento.eventoId(), evento.prestadorId(), evento.tipo(), evento.momento(), agora);
        var m = store.porPrestador(evento.prestadorId());
        if (m == null && evento.mensagemId() != null) {
            var candidato = store.email(evento.mensagemId(), true);
            if (candidato != null && Set.of(A_ENVIAR, INCERTO).contains(candidato.getEstado()) && candidato.getPrestadorId() == null) {
                var d = store.destinatario(candidato.getEmpresaId(), candidato.getDestinatarioId(), false);
                if (d != null && d.getEmail().equalsIgnoreCase(evento.destinatario())) {
                    m = candidato;
                    associarPrestador(m, evento.prestadorId(), evento.momento());
                }
            }
        }
        if (m != null) aplicarEventos(m);
    }

    @Transactional
    public void reconciliar(UUID empresa, UUID envio, UUID convite, UUID ator, Reconciliacao prova) {
        empresas.autorizar(empresa, ator, GERIR_MEMBROS);
        var c = store.convite(convite, false);
        if (c == null || !empresa.equals(c.getEmpresaId()) || !envio.equals(c.getEnvioId()) || c.getEntregaId() == null) {
            throw ConfiguracaoContabilistaService.naoEncontrado();
        }
        var m = store.email(c.getEntregaId(), true);
        if (m == null || m.getEstado() != INCERTO) throw FaturaPedidoException.invalido("Só pode reconciliar uma tentativa com resultado incerto.");
        if (prova == null || prova.motivo() == null || prova.motivo().isBlank() || prova.motivo().length() > 200
                || prova.motivo().chars().anyMatch(Character::isISOControl)) {
            throw FaturaPedidoException.invalido("Indique a referência da verificação efetuada no prestador.");
        }
        if (prova.aceite()) {
            if (!idPrestador(prova.prestadorId())) throw FaturaPedidoException.invalido("Indique o identificador do prestador.");
            associarPrestador(m, prova.prestadorId(), Instant.now());
            aplicarEventos(m);
        } else {
            m.setEstado(FALHA);
            m.setErro("NAO_ACEITE_RECONCILIADO");
        }
        configuracao.auditar(empresa, envio, c.getDestinatarioId(), ator, "ENVIO_RECONCILIADO",
                Map.of("resultado", prova.aceite() ? "ACEITE" : "NAO_ACEITE", "motivo", prova.motivo().strip()));
    }

    private void aplicarEventos(EnvioOutbox m) {
        for (var e : store.eventos(m.getPrestadorId())) {
            if (m.getUltimoEventoEm() != null && e.getMomento().isBefore(m.getUltimoEventoEm())) continue;
            if ("email.sent".equals(e.getTipo())) {
                if (m.getAceiteEm() == null) m.setAceiteEm(e.getMomento());
            } else if ("email.delivered".equals(e.getTipo())) {
                if (m.getUltimoEventoEm() != null && e.getMomento().equals(m.getUltimoEventoEm()) && m.getEstado() == FALHA) continue;
                m.setEstado(ENTREGUE);
                if (m.getEntregueEm() == null) m.setEntregueEm(e.getMomento());
                m.setErro(null);
            } else {
                m.setEstado(FALHA);
                m.setErro("ENTREGA_FALHOU");
            }
            m.setUltimoEventoEm(e.getMomento());
        }
    }

    private static void associarPrestador(EnvioOutbox m, String id, Instant agora) {
        if (!idPrestador(id)) { m.setEstado(INCERTO); m.setErro("SEM_ID_PRESTADOR"); return; }
        m.setPrestadorId(id);
        m.setEstado(ACEITE);
        if (m.getAceiteEm() == null) m.setAceiteEm(agora);
        m.setErro(null);
    }

    private static boolean idPrestador(String id) { return id != null && id.matches("[A-Za-z0-9-]{8,100}"); }

    private static void cancelar(EnvioOutbox m, String motivo) {
        m.setEstado(CANCELADO);
        m.setErro(motivo);
    }
}
