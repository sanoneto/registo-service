package com.aneto.registo_horas_service.faturas.envios;

import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import com.aneto.registo_horas_service.faturas.exportacao.FormatoExportacao;
import com.aneto.registo_horas_service.faturas.modelos.*;
import com.aneto.registo_horas_service.faturas.repository.EmpresaRepository;
import com.aneto.registo_horas_service.faturas.service.EmpresaService;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static com.aneto.registo_horas_service.faturas.envios.CalendarioContabilistico.Periodicidade;
import static com.aneto.registo_horas_service.faturas.modelos.PermissaoEmpresa.GERIR_MEMBROS;
import static com.aneto.registo_horas_service.faturas.modelos.PermissaoEmpresa.ENVIAR;

@Service
@RequiredArgsConstructor
public class ConfiguracaoContabilistaService {
    private static final int MAX_DESTINATARIOS = 10;
    private final EnviosStore store;
    private final EmpresaService empresas;
    private final EmpresaRepository empresaRepo;
    private final ProvasContabilista provas;

    public record Preferencias(Periodicidade periodicidade, int dia, List<FormatoExportacao> formatos,
                               boolean aprovacaoManual, boolean automatico) {}
    public record NovoDestinatario(@NotBlank @Size(max=120) String nome, @NotBlank @Email @Size(max=254) String email) {}
    public record Destinatario(UUID id, String nome, String email, boolean principal, Instant verificadoEm) {}
    public record Alteracao(String acao, UUID autor, Instant momento, Map<String, String> dados) {}
    @Transactional(readOnly = true)
    public List<Destinatario> verificados(UUID empresa, UUID ator) {
        empresas.autorizar(empresa, ator, ENVIAR);
        return store.destinatarios(empresa).stream().filter(d -> d.getVerificadoEm() != null)
                .map(ConfiguracaoContabilistaService::resposta).toList();
    }

    public record Area(Preferencias preferencias, List<Destinatario> destinatarios, List<Alteracao> alteracoes) {}

    @Transactional(readOnly = true)
    public Area consultar(UUID empresa, UUID ator, int paginaAlteracoes) {
        empresas.autorizar(empresa, ator, GERIR_MEMBROS);
        return new Area(preferencias(store.config(empresa)), store.destinatarios(empresa).stream().map(ConfiguracaoContabilistaService::resposta).toList(),
                store.configuracoesAlteradas(empresa, paginaAlteracoes).stream()
                        .map(a -> new Alteracao(a.getAcao(), a.getAutor(), a.getMomento(), a.getDados())).toList());
    }

    @Transactional
    public Preferencias configurar(UUID empresa, UUID ator, Preferencias pedido) {
        bloquearComoProprietario(empresa, ator);
        if (pedido == null || pedido.periodicidade() == null || pedido.dia() < 1 || pedido.dia() > 31
                || pedido.formatos() == null || pedido.formatos().isEmpty() || pedido.formatos().size() > 4
                || pedido.formatos().stream().anyMatch(Objects::isNull)) {
            throw FaturaPedidoException.invalido("Selecione a frequência, o dia e pelo menos um formato.");
        }
        if (pedido.automatico() && (pedido.periodicidade() == Periodicidade.MANUAL ||
                store.destinatarios(empresa).stream().noneMatch(d -> d.getVerificadoEm() != null))) {
            throw FaturaPedidoException.invalido("Os envios automáticos exigem periodicidade e pelo menos um destinatário verificado.");
        }

        EnvioConfiguracao config = store.config(empresa);
        boolean novo = config == null;
        if (novo) { config = new EnvioConfiguracao(); config.setEmpresaId(empresa); }
        config.setAutor(ator);
        config.setPeriodicidade(pedido.periodicidade());
        config.setDia(pedido.dia());
        config.setFormatos(new ArrayList<>(EnumSet.copyOf(pedido.formatos())));
        config.setAprovacaoManual(pedido.aprovacaoManual());
        config.setAutomatico(pedido.automatico());
        if (novo) store.inserir(config);
        auditar(empresa, null, null, ator, "CONFIGURACAO", Map.of(
                "periodicidade", config.getPeriodicidade().name(), "dia", String.valueOf(config.getDia()),
                "formatos", config.getFormatos().toString(), "automatico", String.valueOf(config.isAutomatico()),
                "aprovacaoManual", String.valueOf(config.isAprovacaoManual())));
        return preferencias(config);
    }

    @Transactional
    public Destinatario adicionar(UUID empresa, UUID ator, NovoDestinatario pedido) {
        bloquearComoProprietario(empresa, ator);
        String email = pedido.email().strip().toLowerCase(Locale.ROOT);
        String nome = pedido.nome().strip();
        if (nome.isBlank() || nome.chars().anyMatch(Character::isISOControl) || email.chars().anyMatch(Character::isISOControl)) {
            throw FaturaPedidoException.invalido("Verifique o nome e o endereço do destinatário.");
        }
        var ativos = store.destinatarios(empresa);
        if (ativos.size() >= MAX_DESTINATARIOS) throw FaturaPedidoException.invalido("Número máximo de destinatários atingido.");
        var anterior = store.destinatarioPorEmail(empresa, email);
        if (anterior.filter(EnvioDestinatario::isAtivo).isPresent()) {
            throw new FaturaPedidoException(HttpStatus.CONFLICT, "DESTINATARIO_EXISTENTE", "Este destinatário já está ativo.");
        }
        var d = anterior.orElseGet(EnvioDestinatario::new);
        d.setNome(nome);
        d.setEmail(email);
        d.setEmpresaId(empresa);
        d.setAtivo(true);
        d.setVerificadoEm(null);
        d.setPrincipal(ativos.isEmpty());
        if (anterior.isEmpty()) { d.setId(UUID.randomUUID()); store.inserir(d); }
        criarVerificacao(d, Instant.now());
        auditar(empresa, null, d.getId(), ator, "DESTINATARIO_ADICIONADO", Map.of("nome", nome, "email", email));
        return resposta(d);
    }

    @Transactional
    public void atualizarNome(UUID empresa, UUID ator, UUID id, String nome) {
        bloquearComoProprietario(empresa, ator);
        if (nome == null || nome.isBlank() || nome.length() > 120 || nome.chars().anyMatch(Character::isISOControl)) {
            throw FaturaPedidoException.invalido("Indique um nome válido.");
        }
        var d = obterAtivo(empresa, id);
        d.setNome(nome.strip());
        auditar(empresa, null, id, ator, "NOME_DESTINATARIO", Map.of("nome", d.getNome()));
    }

    @Transactional
    public void tornarPrincipal(UUID empresa, UUID ator, UUID id) {
        bloquearComoProprietario(empresa, ator);
        var d = obterAtivo(empresa, id);
        if (d.isPrincipal()) return;
        store.destinatarios(empresa).forEach(item -> item.setPrincipal(false));
        store.sincronizar();
        d.setPrincipal(true);
        auditar(empresa, null, id, ator, "DESTINATARIO_PRINCIPAL", Map.of());
    }

    @Transactional
    public void verificarNovamente(UUID empresa, UUID ator, UUID id) {
        bloquearComoProprietario(empresa, ator);
        var d = obterAtivo(empresa, id);
        if (d.getVerificadoEm() != null) return;
        Instant agora = Instant.now();
        var anterior = d.getVerificacaoId() == null ? null : store.email(d.getVerificacaoId(), false);
        if (anterior != null && anterior.getCriadoEm().plusSeconds(120).isAfter(agora)) {
            throw new FaturaPedidoException(HttpStatus.TOO_MANY_REQUESTS, "AGUARDE_VERIFICACAO", "Aguarde antes de pedir outra verificação.");
        }
        criarVerificacao(d, agora);
        auditar(empresa, null, id, ator, "VERIFICACAO_PEDIDA", Map.of());
    }

    @Transactional
    public void desativar(UUID empresa, UUID ator, UUID id) {
        bloquearComoProprietario(empresa, ator);
        var d = obterAtivo(empresa, id);
        boolean principal = d.isPrincipal();
        d.setAtivo(false);
        d.setPrincipal(false);
        d.setVerificadoEm(null);
        d.setVerificacaoId(null);
        store.sincronizar();
        var restantes = store.destinatarios(empresa);
        if (principal && !restantes.isEmpty()) restantes.getFirst().setPrincipal(true);
        if (restantes.stream().noneMatch(r -> r.getVerificadoEm() != null)) {
            var config = store.config(empresa);
            if (config != null) config.setAutomatico(false);
        }
        store.revogarDestinatario(empresa, id, Instant.now());
        auditar(empresa, null, id, ator, "DESTINATARIO_DESATIVADO", Map.of());
    }

    @Transactional
    public void confirmarDestinatario(String token) {
        UUID id = provas.seletor(token);
        var mensagem = store.email(id, true);
        Instant agora = Instant.now();
        if (mensagem == null || mensagem.getTipo() != EnvioOutbox.Tipo.VERIFICACAO || !agora.isBefore(mensagem.getExpiraEm()) ||
                !provas.confere(mensagem.getProvaHash(), token)) throw ProvasContabilista.recusado();
        var d = store.destinatario(mensagem.getEmpresaId(), mensagem.getDestinatarioId(), true);
        if (d == null || !d.isAtivo() || !id.equals(d.getVerificacaoId())) throw ProvasContabilista.recusado();
        d.setVerificadoEm(agora);
        d.setVerificacaoId(null);
        mensagem.setProvaHash(null);
        auditar(d.getEmpresaId(), null, d.getId(), null, "DESTINATARIO_VERIFICADO", Map.of());
    }

    private void criarVerificacao(EnvioDestinatario d, Instant agora) {
        var email = novoEmail(d.getEmpresaId(), d.getId(), null, EnvioOutbox.Tipo.VERIFICACAO, agora, agora.plus(Duration.ofHours(12)));
        email.setProvaHash(provas.hash(provas.token("verificacao", email.getId())));
        store.inserir(email);
        d.setVerificacaoId(email.getId());
    }

    static EnvioOutbox novoEmail(UUID empresa, UUID destinatario, UUID convite, EnvioOutbox.Tipo tipo, Instant agora, Instant fim) {
        var email = new EnvioOutbox();
        email.setId(UUID.randomUUID());
        email.setEmpresaId(empresa);
        email.setDestinatarioId(destinatario);
        email.setConviteId(convite);
        email.setTipo(tipo);
        email.setEstado(EnvioOutbox.Estado.PENDENTE);
        email.setCriadoEm(agora);
        email.setProximaEm(agora);
        email.setExpiraEm(fim);
        return email;
    }

    void auditar(UUID empresa, UUID envio, UUID destinatario, UUID ator, String acao, Map<String, String> dados) {
        var audit = new EnvioAuditoria();
        audit.setId(UUID.randomUUID());
        audit.setEmpresaId(empresa);
        audit.setEnvioId(envio);
        audit.setDestinatarioId(destinatario);
        audit.setAutor(ator);
        audit.setAcao(acao);
        audit.setMomento(Instant.now());
        audit.setDados(dados);
        store.inserir(audit);
    }

    private void bloquearComoProprietario(UUID empresa, UUID ator) {
        empresas.autorizar(empresa, ator, GERIR_MEMBROS);
        empresaRepo.bloquearPorId(empresa).orElseThrow(ConfiguracaoContabilistaService::naoEncontrado);
        empresas.autorizar(empresa, ator, GERIR_MEMBROS);
    }

    private EnvioDestinatario obterAtivo(UUID empresa, UUID id) {
        var d = store.destinatario(empresa, id, true);
        if (d == null || !d.isAtivo()) throw naoEncontrado();
        return d;
    }

    private static Destinatario resposta(EnvioDestinatario d) {
        return new Destinatario(d.getId(), d.getNome(), d.getEmail(), d.isPrincipal(), d.getVerificadoEm());
    }

    static Preferencias preferencias(EnvioConfiguracao config) {
        return config == null ? new Preferencias(Periodicidade.MANUAL, 5, List.of(FormatoExportacao.ZIP), true, false)
                : new Preferencias(config.getPeriodicidade(), config.getDia(), config.getFormatos(), config.isAprovacaoManual(), config.isAutomatico());
    }

    static FaturaPedidoException naoEncontrado() {
        return new FaturaPedidoException(HttpStatus.NOT_FOUND, "ENVIO_NAO_ENCONTRADO", "Envio ou destinatário indisponível nesta empresa.");
    }
}
