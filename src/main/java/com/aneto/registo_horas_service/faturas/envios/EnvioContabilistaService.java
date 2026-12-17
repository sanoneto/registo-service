package com.aneto.registo_horas_service.faturas.envios;

import com.aneto.registo_horas_service.faturas.consulta.*;
import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import com.aneto.registo_horas_service.faturas.exportacao.*;
import com.aneto.registo_horas_service.faturas.modelos.*;
import com.aneto.registo_horas_service.faturas.repository.*;
import com.aneto.registo_horas_service.faturas.service.EmpresaService;
import com.aneto.registo_horas_service.faturas.service.DocumentosFiscais;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.aneto.registo_horas_service.faturas.consulta.ConsultaFaturasRepository.especificacao;
import static com.aneto.registo_horas_service.faturas.envios.ConfiguracaoContabilistaService.naoEncontrado;
import static com.aneto.registo_horas_service.faturas.modelos.PermissaoEmpresa.*;

@Service
@RequiredArgsConstructor
public class EnvioContabilistaService {
    private static final int MAX_FATURAS = 2000;
    private static final Duration ACESSO_MAXIMO = Duration.ofHours(12);
    private final EnviosStore store;
    private final EmpresaService empresas;
    private final EmpresaRepository empresaRepo;
    private final FaturaRepository faturas;
    private final ExportacoesService exportacoes;
    private final ConfiguracaoContabilistaService configuracao;
    private final ProvasContabilista provas;

    public enum Disponibilidade { PENDENTE, JA_ENVIADA, CORRIGIDA, RESERVADA }
    public record Pedido(FiltroFaturas filtro, List<UUID> faturas, List<UUID> destinatarios,
                         List<FormatoExportacao> formatos, boolean complementar, String confirmacao) {}
    public record LinhaResumo(FaturaConsultada.Linha fatura, Disponibilidade estado, boolean aposFecho) {}
    public record Contacto(UUID id, String nome, String email) {}
    public record Resumo(List<LinhaResumo> faturas, List<Contacto> destinatarios, List<FormatoExportacao> formatos,
                         List<FaturaConsultada.Total> totais, String confirmacao) {}
    public record Entrega(UUID convite, String nome, String email, EnvioOutbox.Estado entrega, Instant aceiteEm,
                          Instant entregueEm, Instant primeiroAcesso, Instant ultimoDownload, Instant revogadoEm,
                          Instant expiraEm, int tentativas, int publicacoes, String erro) {}
    public record Historico(UUID id, LocalDate inicio, LocalDate fim, UUID autor, String tipo,
                            EnvioContabilista.Estado estado, Instant criadoEm, Instant aprovadoEm, UUID reenvioDe,
                            List<FormatoExportacao> formatos, List<Entrega> destinatarios, int faturas) {}
    private record Selecao(FiltroFaturas filtro, List<Fatura> faturas, List<EnvioDestinatario> destinatarios,
                           List<FormatoExportacao> formatos, Resumo resumo) {}

    @Transactional(readOnly = true)
    public Resumo antever(UUID empresa, UUID ator, Pedido pedido) {
        empresas.autorizar(empresa, ator, ENVIAR);
        return selecionar(empresa, pedido).resumo();
    }

    @Transactional
    public Historico enviar(UUID empresa, UUID ator, Pedido pedido) {
        bloquearEnvios(empresa, ator);
        var selecao = selecionar(empresa, pedido);
        if (!selecao.resumo().confirmacao().equals(pedido.confirmacao())) {
            throw new FaturaPedidoException(HttpStatus.CONFLICT, "RESUMO_ALTERADO", "Atualize o resumo antes de confirmar o envio.");
        }
        var envio = criar(empresa, ator, selecao, pedido.complementar() ? "COMPLEMENTAR" : "MANUAL", null, false);
        return historico(envio);
    }

    @Transactional
    public void planear(UUID empresa, Instant agora) {
        var config = store.config(empresa);
        if (config == null || !config.isAutomatico()) return;
        bloquearEnvios(empresa, config.getAutor());
        // Após o bloqueio, lê a configuração atualizada pelo proprietário.
        config = store.atualizarConfig(empresa);
        if (config == null || !config.isAutomatico()) return;
        empresas.autorizar(empresa, config.getAutor(), ENVIAR);
        var periodo = CalendarioContabilistico.periodoFechado(config.getPeriodicidade(), agora, config.getDia());
        if (periodo == null || agora.atZone(CalendarioContabilistico.LISBOA).toLocalDate().isBefore(periodo.diaPrevisto())) return;
        String chave = periodo.chave(config.getPeriodicidade());
        if (store.existeAutomatico(empresa, chave)) return;
        var filtro = new FiltroFaturas(periodo.inicio(), periodo.fim(), null, null, null, null, null, null);
        var pedido = new Pedido(filtro, null, null, config.getFormatos(), false, null);
        var selecao = selecionar(empresa, pedido);
        if (selecao.faturas().isEmpty()) return;
        criar(empresa, config.getAutor(), selecao, "AUTOMATICO", chave, config.isAprovacaoManual());
    }

    @Transactional
    public Historico aprovar(UUID empresa, UUID ator, UUID id) {
        bloquearEnvios(empresa, ator);
        var envio = obter(empresa, id);
        if (envio.getEstado() != EnvioContabilista.Estado.AGUARDA_APROVACAO) throw estadoInvalido();
        boolean algumVerificado = store.convites(empresa, List.of(id)).stream()
                .anyMatch(c -> verificado(c, store.destinatario(empresa, c.getDestinatarioId(), false)));
        if (!algumVerificado) throw FaturaPedidoException.invalido("Nenhum dos destinatários do lote está autorizado.");
        envio.setRelatorios(exportacoes.retomarParaEnvio(empresa, ator, envio.getRelatorios()));
        envio.setAprovadoEm(Instant.now());
        envio.setEstado(EnvioContabilista.Estado.PREPARACAO);
        configuracao.auditar(empresa, id, null, ator, "ENVIO_APROVADO", Map.of());
        return historico(envio);
    }

    @Transactional
    public Historico reenviar(UUID empresa, UUID ator, UUID id) {
        bloquearEnvios(empresa, ator);
        var anterior = obter(empresa, id);
        var antigos = store.convites(empresa, List.of(id));
        if (anterior.getEstado() == EnvioContabilista.Estado.AGUARDA_APROVACAO || anterior.getEstado() == EnvioContabilista.Estado.PREPARACAO
                || antigos.stream().map(EnvioConvite::getEntregaId).filter(Objects::nonNull).anyMatch(this::resultadoEmAberto)) {
            throw new FaturaPedidoException(HttpStatus.CONFLICT, "ENVIO_POR_RECONCILIAR", "Aguarde a preparação ou reconcilie o envio anterior.");
        }
        var destinatarios = antigos.stream().map(c -> {
                    var d = store.destinatario(empresa, c.getDestinatarioId(), false);
                    return verificado(c, d) ? d : null;
                }).filter(Objects::nonNull).toList();
        if (destinatarios.isEmpty()) throw FaturaPedidoException.invalido("O envio anterior não tem destinatários verificados e ativos.");
        var relatorios = exportacoes.retomarParaEnvio(empresa, ator, anterior.getRelatorios());
        var novo = inicial(empresa, ator, anterior.getInicio(), anterior.getFim(), "REENVIO", null, false);
        novo.setRelatorios(relatorios);
        novo.setTotais(anterior.getTotais());
        novo.setReenvioDe(id);
        store.inserir(novo);
        for (var item : store.faturasDoEnvio(empresa, id)) {
            inserirItem(novo, item.getFaturaId(), item.getRevisao(), item.isAposFecho());
        }
        destinatarios.forEach(d -> inserirConvite(novo, d));
        for (EnvioConvite convite : antigos) {
            var atualizado = store.convite(convite.getId(), true);
            revogarConvite(atualizado, Instant.now());
        }
        configuracao.auditar(empresa, novo.getId(), null, ator, "REENVIO_AUTORIZADO", Map.of("envioAnterior", id.toString()));
        return historico(novo);
    }

    @Transactional
    public void revogar(UUID empresa, UUID ator, UUID id) {
        bloquearEnvios(empresa, ator);
        var envio = obter(empresa, id);
        if (envio.getEstado() == EnvioContabilista.Estado.REVOGADO) return;
        envio.setEstado(EnvioContabilista.Estado.REVOGADO);
        Instant agora = Instant.now();
        for (var convite : store.convites(empresa, List.of(id))) revogarConvite(store.convite(convite.getId(), true), agora);
        configuracao.auditar(empresa, id, null, ator, "ACESSO_REVOGADO", Map.of());
    }

    @Transactional(readOnly = true)
    public String ligacaoPartilha(UUID empresa, UUID ator, UUID id, UUID conviteId) {
        empresas.autorizar(empresa, ator, ENVIAR);
        var envio = store.envio(empresa, id, false);
        var convite = store.convite(conviteId, false);
        if (envio == null || envio.getEstado() != EnvioContabilista.Estado.EM_ENVIO || convite == null
                || !empresa.equals(convite.getEmpresaId()) || !id.equals(convite.getEnvioId())
                || convite.getRevogadoEm() != null || convite.getExpiraEm() == null
                || !Instant.now().isBefore(convite.getExpiraEm())
                || !verificado(convite, store.destinatario(empresa, convite.getDestinatarioId(), false))) {
            throw ProvasContabilista.recusado();
        }
        String token = provas.token("convite", conviteId);
        if (!provas.confere(convite.getTokenHash(), token)) throw ProvasContabilista.recusado();
        return provas.link("convite", token).toString();
    }

    @Transactional(readOnly = true)
    public List<Historico> historico(UUID empresa, UUID ator, int pagina) {
        empresas.autorizar(empresa, ator, ENVIAR);
        return store.historico(empresa, pagina).stream().map(this::historico).toList();
    }

    @Transactional
    public void prepararFila(Instant agora) {
        for (var envio : store.preparar(25)) {
            var estados = envio.getRelatorios().values().stream().map(id -> exportacoes.estadoParaEnvio(envio.getEmpresaId(), id)).toList();
            if (estados.stream().anyMatch(e -> e.estado() == ExportacaoFaturas.Estado.FALHOU
                    || e.estado() == ExportacaoFaturas.Estado.EXPIRADA)) {
                falharPreparacao(envio, "RELATORIO_INDISPONIVEL");
                continue;
            }
            if (estados.isEmpty() || estados.stream().anyMatch(e -> e.estado() != ExportacaoFaturas.Estado.DISPONIVEL)) continue;
            Instant limite = estados.stream().map(ExportacoesService.Estado::expiraEm).min(Instant::compareTo).orElseThrow();
            Instant expira = agora.plus(ACESSO_MAXIMO).isBefore(limite) ? agora.plus(ACESSO_MAXIMO) : limite;
            if (expira.isBefore(agora.plus(Duration.ofMinutes(5)))) { falharPreparacao(envio, "RELATORIO_EXPIRADO"); continue; }

            var exportacao = envio.getRelatorios().values().iterator().next();
            envio.setQuantidadeOriginais(store.quantidadeOriginais(envio.getEmpresaId(), exportacao));
            int quantidade = 0;
            for (var convite : store.convites(envio.getEmpresaId(), List.of(envio.getId()))) {
                var d = store.destinatario(envio.getEmpresaId(), convite.getDestinatarioId(), false);
                if (!verificado(convite, d)) {
                    var cancelada = ConfiguracaoContabilistaService.novoEmail(envio.getEmpresaId(), convite.getDestinatarioId(),
                            convite.getId(), EnvioOutbox.Tipo.CONVITE, agora, expira);
                    cancelada.setEstado(EnvioOutbox.Estado.CANCELADO);
                    cancelada.setErro("DESTINATARIO_INATIVO");
                    store.inserir(cancelada);
                    convite.setEntregaId(cancelada.getId());
                    continue;
                }
                convite.setExpiraEm(expira);
                convite.setTokenHash(provas.hash(provas.token("convite", convite.getId())));
                var email = ConfiguracaoContabilistaService.novoEmail(envio.getEmpresaId(), d.getId(), convite.getId(),
                        EnvioOutbox.Tipo.CONVITE, agora, expira);
                store.inserir(email);
                convite.setEntregaId(email.getId());
                quantidade++;
            }
            if (quantidade == 0) falharPreparacao(envio, "SEM_DESTINATARIOS_VERIFICADOS");
            else envio.setEstado(EnvioContabilista.Estado.EM_ENVIO);
        }
    }

    private void falharPreparacao(EnvioContabilista envio, String codigo) {
        envio.setEstado(EnvioContabilista.Estado.FALHA_PREPARACAO);
        configuracao.auditar(envio.getEmpresaId(), envio.getId(), null, null, "FALHA_PREPARACAO", Map.of("codigo", codigo));
    }

    private Selecao selecionar(UUID empresa, Pedido pedido) {
        if (pedido == null || pedido.filtro() == null) throw FaturaPedidoException.invalido("Indique o período contabilístico.");
        var filtro = pedido.filtro().validar();
        var config = ConfiguracaoContabilistaService.preferencias(store.config(empresa));
        var formatos = pedido.formatos() == null ? config.formatos() : pedido.formatos();
        if (formatos.isEmpty() || formatos.size() > 4 || formatos.stream().anyMatch(Objects::isNull)) {
            throw FaturaPedidoException.invalido("Indique pelo menos um formato.");
        }
        formatos = List.copyOf(EnumSet.copyOf(formatos));
        var ids = pedido.destinatarios();
        var escolhidos = store.destinatarios(empresa).stream()
                .filter(d -> d.getVerificadoEm() != null && (ids == null || ids.contains(d.getId()))).toList();
        if (escolhidos.isEmpty() || (ids != null && escolhidos.size() != ids.size())) {
            throw FaturaPedidoException.invalido("Selecione destinatários ativos e verificados.");
        }
        var criterio = especificacao(empresa, filtro);
        var explicitas = pedido.faturas();
        if (explicitas != null) {
            if (explicitas.isEmpty() || explicitas.size() > MAX_FATURAS || explicitas.stream().anyMatch(Objects::isNull)
                    || new HashSet<>(explicitas).size() != explicitas.size()) throw FaturaPedidoException.invalido("Seleção de faturas inválida.");
            criterio = criterio.and((f, q, cb) -> f.get("id").in(explicitas));
        }
        var encontradas = faturas.findAll(criterio, PageRequest.of(0, MAX_FATURAS + 1, OrdemFaturas.DATA_ASC.sort())).getContent();
        if (encontradas.size() > MAX_FATURAS || (explicitas != null && encontradas.size() != explicitas.size())) {
            throw FaturaPedidoException.invalido("Reduza a seleção ou verifique as faturas incluídas no período.");
        }
        var anteriores = store.enviosDasFaturas(empresa, encontradas.stream().map(Fatura::getId).toList());
        var convites = store.convites(empresa, anteriores.stream().map(EnvioFaturaItem::getEnvioId).distinct().toList());
        var mensagens = store.emails(empresa, convites.stream().map(EnvioConvite::getEntregaId).filter(Objects::nonNull).toList())
                .stream().collect(Collectors.toMap(EnvioOutbox::getId, Function.identity()));
        var porFatura = anteriores.stream().collect(Collectors.groupingBy(EnvioFaturaItem::getFaturaId));
        var porEnvio = convites.stream().collect(Collectors.groupingBy(EnvioConvite::getEnvioId));
        var linhas = new ArrayList<LinhaResumo>();
        var selecionadas = new ArrayList<Fatura>();
        var assinatura = new StringBuilder(filtro.inicio().toString()).append('/').append(filtro.fim()).append('/').append(formatos)
                .append('/').append(escolhidos.stream().map(EnvioDestinatario::getId).sorted().toList()).append('/').append(pedido.complementar());
        for (Fatura f : encontradas) {
            String revisao = revisao(f);
            boolean tardia = CalendarioContabilistico.registoPosterior(f.getConfirmadaEm(), filtro.fim());
            var estado = disponibilidade(revisao, escolhidos, porFatura.getOrDefault(f.getId(), List.of()), porEnvio, mensagens);
            linhas.add(new LinhaResumo(FaturaConsultada.Linha.de(f), estado, tardia));
            if (estado == Disponibilidade.PENDENTE || estado == Disponibilidade.CORRIGIDA) selecionadas.add(f);
            assinatura.append('/').append(f.getId()).append('/').append(revisao).append('/').append(estado);
        }
        var contactos = escolhidos.stream().map(d -> new Contacto(d.getId(), d.getNome(), d.getEmail())).toList();
        var resumo = new Resumo(List.copyOf(linhas), contactos, formatos, totais(selecionadas),
                DocumentosFiscais.sha256(assinatura.toString().getBytes(StandardCharsets.UTF_8)));
        return new Selecao(filtro, selecionadas, escolhidos, formatos, resumo);
    }

    private Disponibilidade disponibilidade(String revisao, List<EnvioDestinatario> escolhidos, List<EnvioFaturaItem> anteriores,
                                            Map<UUID, List<EnvioConvite>> porEnvio, Map<UUID, EnvioOutbox> mensagens) {
        Set<UUID> ids = escolhidos.stream().map(EnvioDestinatario::getId).collect(Collectors.toSet());
        Set<UUID> iguais = new HashSet<>();
        boolean enviada = false;
        boolean reservada = false;
        for (var anterior : anteriores) {
            boolean mesma = revisao.equals(anterior.getRevisao());
            for (var convite : porEnvio.getOrDefault(anterior.getEnvioId(), List.of())) {
                if (!ids.contains(convite.getDestinatarioId())) continue;
                var m = mensagens.get(convite.getEntregaId());
                if (m != null && m.getAceiteEm() != null) {
                    enviada = true;
                    if (mesma) iguais.add(convite.getDestinatarioId());
                }
                if (convite.getRevogadoEm() == null && (m == null || Set.of(EnvioOutbox.Estado.PENDENTE,
                        EnvioOutbox.Estado.A_ENVIAR, EnvioOutbox.Estado.INCERTO).contains(m.getEstado()))) reservada = true;
                if (m != null && m.getEstado() == EnvioOutbox.Estado.INCERTO) reservada = true;
            }
        }
        if (iguais.containsAll(ids)) return Disponibilidade.JA_ENVIADA;
        if (reservada) return Disponibilidade.RESERVADA;
        return enviada ? Disponibilidade.CORRIGIDA : Disponibilidade.PENDENTE;
    }

    private EnvioContabilista criar(UUID empresa, UUID ator, Selecao selecao, String tipo, String chave, boolean aguarda) {
        if (selecao.faturas().isEmpty()) throw FaturaPedidoException.invalido("Não há faturas pendentes ou corrigidas nesta seleção.");
        var f = selecao.filtro();
        var envio = inicial(empresa, ator, f.inicio(), f.fim(), tipo, chave, aguarda);
        envio.setRelatorios(exportacoes.paraEnvio(empresa, ator, f, selecao.faturas(), selecao.formatos()));
        envio.setTotais(selecao.resumo().totais());
        store.inserir(envio);
        for (var item : selecao.faturas()) inserirItem(envio, item.getId(), revisao(item), CalendarioContabilistico.registoPosterior(item.getConfirmadaEm(), f.fim()));
        selecao.destinatarios().forEach(d -> inserirConvite(envio, d));
        configuracao.auditar(empresa, envio.getId(), null, ator, "ENVIO_PREPARADO", Map.of("tipo", tipo));
        return envio;
    }

    private static EnvioContabilista inicial(UUID empresa, UUID ator, LocalDate inicio, LocalDate fim, String tipo, String chave, boolean aguarda) {
        var s = new EnvioContabilista();
        s.setId(UUID.randomUUID()); s.setEmpresaId(empresa); s.setAutor(ator);
        s.setInicio(inicio); s.setFim(fim); s.setTipo(tipo); s.setChaveAutomatica(chave);
        s.setCriadoEm(Instant.now()); s.setAprovadoEm(aguarda ? null : s.getCriadoEm());
        s.setEstado(aguarda ? EnvioContabilista.Estado.AGUARDA_APROVACAO : EnvioContabilista.Estado.PREPARACAO);
        return s;
    }

    private void inserirItem(EnvioContabilista envio, UUID fatura, String revisao, boolean tardia) {
        var item = new EnvioFaturaItem();
        item.setId(UUID.randomUUID()); item.setEmpresaId(envio.getEmpresaId()); item.setEnvioId(envio.getId());
        item.setFaturaId(fatura); item.setRevisao(revisao); item.setAposFecho(tardia);
        store.inserir(item);
    }

    private void inserirConvite(EnvioContabilista envio, EnvioDestinatario d) {
        var c = new EnvioConvite();
        c.setId(UUID.randomUUID()); c.setEmpresaId(envio.getEmpresaId()); c.setEnvioId(envio.getId());
        c.setDestinatarioId(d.getId()); c.setEmail(d.getEmail()); c.setNome(d.getNome());
        store.inserir(c);
    }

    private Historico historico(EnvioContabilista envio) {
        var convites = store.convites(envio.getEmpresaId(), List.of(envio.getId()));
        var mensagens = store.emails(envio.getEmpresaId(), convites.stream().map(EnvioConvite::getEntregaId)
                .filter(Objects::nonNull).toList()).stream().collect(Collectors.toMap(EnvioOutbox::getId, Function.identity()));
        var entregas = convites.stream().map(c -> {
            var m = mensagens.get(c.getEntregaId());
            return new Entrega(c.getId(), c.getNome(), c.getEmail(), m == null ? null : m.getEstado(),
                    m == null ? null : m.getAceiteEm(), m == null ? null : m.getEntregueEm(), c.getPrimeiroAcesso(),
                    c.getUltimoDownload(), c.getRevogadoEm(), c.getExpiraEm(), m == null ? 0 : m.getTentativas(),
                    m == null ? 0 : m.getPublicacoes(), m == null ? null : m.getErro());
        }).toList();
        return new Historico(envio.getId(), envio.getInicio(), envio.getFim(), envio.getAutor(), envio.getTipo(), envio.getEstado(),
                envio.getCriadoEm(), envio.getAprovadoEm(), envio.getReenvioDe(), List.copyOf(envio.getRelatorios().keySet()),
                entregas, store.faturasDoEnvio(envio.getEmpresaId(), envio.getId()).size());
    }

    private static List<FaturaConsultada.Total> totais(List<Fatura> selecionadas) {
        return selecionadas.stream().collect(Collectors.groupingBy(Fatura::getMoeda, TreeMap::new, Collectors.toList()))
                .entrySet().stream().map(e -> {
                    var linhas = e.getValue();
                    var total = linhas.stream().map(Fatura::getTotal).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
                    var iva = linhas.stream().map(Fatura::getIva).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
                    return new FaturaConsultada.Total(e.getKey(), linhas.size(), total.subtract(iva), iva, total);
                }).toList();
    }

    private static String revisao(Fatura f) {
        return DocumentosFiscais.sha256((f.getConfirmacaoSha256() + "/" + Objects.toString(f.getCategoria(), ""))
                .getBytes(StandardCharsets.UTF_8));
    }

    static boolean verificado(EnvioConvite c, EnvioDestinatario d) {
        return d != null && d.isAtivo() && d.getVerificadoEm() != null && d.getEmail().equals(c.getEmail());
    }

    static void revogarConvite(EnvioConvite c, Instant agora) {
        if (c.getRevogadoEm() == null) c.setRevogadoEm(agora);
        c.setSessaoHash(null);
        c.setDesafioHash(null);
    }

    private boolean resultadoEmAberto(UUID id) {
        var m = store.email(id, false);
        return m != null && Set.of(EnvioOutbox.Estado.INCERTO, EnvioOutbox.Estado.PENDENTE, EnvioOutbox.Estado.A_ENVIAR).contains(m.getEstado());
    }

    private void bloquearEnvios(UUID empresa, UUID ator) {
        empresas.autorizar(empresa, ator, ENVIAR);
        empresas.autorizar(empresa, ator, EXPORTAR);
        empresaRepo.bloquearPorId(empresa).orElseThrow(ConfiguracaoContabilistaService::naoEncontrado);
        empresas.autorizar(empresa, ator, ENVIAR);
    }

    private EnvioContabilista obter(UUID empresa, UUID id) {
        var envio = store.envio(empresa, id, true);
        if (envio == null) throw naoEncontrado();
        return envio;
    }

    private static FaturaPedidoException estadoInvalido() {
        return new FaturaPedidoException(HttpStatus.CONFLICT, "ESTADO_ENVIO_INVALIDO", "O estado atual não permite esta operação.");
    }
}
