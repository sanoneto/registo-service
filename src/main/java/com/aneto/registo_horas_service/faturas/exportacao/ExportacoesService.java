package com.aneto.registo_horas_service.faturas.exportacao;

import com.aneto.registo_horas_service.faturas.consulta.FaturaConsultada;
import com.aneto.registo_horas_service.faturas.consulta.OrdemFaturas;
import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import com.aneto.registo_horas_service.faturas.modelos.*;
import com.aneto.registo_horas_service.faturas.repository.*;
import com.aneto.registo_horas_service.faturas.service.EmpresaService;
import com.aneto.registo_horas_service.faturas.storage.DocumentStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.aneto.registo_horas_service.faturas.consulta.ConsultaFaturasRepository.especificacao;
import static com.aneto.registo_horas_service.faturas.modelos.ExportacaoFaturas.Estado.*;
import static com.aneto.registo_horas_service.faturas.modelos.PermissaoEmpresa.EXPORTAR;

@Service
@RequiredArgsConstructor
public class ExportacoesService {
    private final EmpresaService empresas;
    private final EmpresaRepository empresaRepository;
    private final ExportacaoFaturasRepository exportacoes;
    private final ExportacaoFaturaItemRepository itens;
    private final FaturaRepository faturas;
    private final FaturaIvaRepository iva;
    private final DocumentoFaturaRepository documentos;
    private final DocumentStorageService armazenamento;
    private final LimitesExportacao limites;

    public record Estado(UUID id, UUID autor, FormatoExportacao formato, ExportacaoFaturas.Estado estado,
                         LocalDate inicio, LocalDate fim, int faturas, Instant criadaEm, Instant geradaEm,
                         Instant expiraEm, String erro) {}
    record Reserva(UUID empresa, UUID id, UUID token, UUID ator, FormatoExportacao formato) {}

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Estado criar(UUID empresa, UUID ator, PedidoExportacao pedido) {
        empresas.autorizar(empresa, ator, EXPORTAR);
        if (!limites.enabled()) {
            throw new FaturaPedidoException(HttpStatus.SERVICE_UNAVAILABLE, "EXPORTACOES_DESATIVADAS", "A geração de relatórios está desativada neste ambiente.");
        }
        if (pedido == null || pedido.formato() == null || pedido.filtro() == null) {
            throw FaturaPedidoException.invalido("Preencha o formato e o período de exportação.");
        }
        var filtros = pedido.filtro().validar();
        var csv = OpcoesCsv.normalizar(pedido.csv());
        var autorizada = empresaRepository.bloquearPorId(empresa).orElseThrow(ExportacoesService::indisponivel);
        empresas.autorizar(empresa, ator, EXPORTAR);
        if (exportacoes.countByEmpresaIdAndEstadoIn(empresa, List.of(PENDENTE, A_PROCESSAR)) >= limites.filaEmpresa()) {
            throw new FaturaPedidoException(HttpStatus.TOO_MANY_REQUESTS, "FILA_EXPORTACAO_CHEIA", "Aguarde os relatórios que já estão em processamento.");
        }

        Specification<Fatura> criterio = especificacao(empresa, filtros);
        List<UUID> selecao = pedido.faturas();
        if (selecao != null) {
            if (selecao.isEmpty() || selecao.size() > limites.maxFaturas() || selecao.stream().anyMatch(Objects::isNull)
                    || new HashSet<>(selecao).size() != selecao.size()) {
                throw FaturaPedidoException.invalido("Seleção de faturas inválida ou acima do limite.");
            }
            criterio = criterio.and((f, query, cb) -> f.get("id").in(selecao));
        }
        var ordenacao = pedido.ordem() == null ? OrdemFaturas.DATA_DESC : pedido.ordem();
        var resultado = faturas.findAll(criterio, PageRequest.of(0, limites.maxFaturas() + 1, ordenacao.sort()));
        var selecionadas = resultado.getContent();
        if (selecionadas.isEmpty() || (selecao != null && selecao.size() != selecionadas.size())) {
            throw FaturaPedidoException.invalido("A seleção não contém faturas disponíveis no período e filtros indicados.");
        }
        if (selecionadas.size() > limites.maxFaturas()) {
            throw new FaturaPedidoException(HttpStatus.UNPROCESSABLE_ENTITY, "LIMITE_EXPORTACAO", "Reduza o intervalo ou selecione menos faturas.");
        }
        var porFatura = agrupar(iva.findByEmpresaIdAndFaturaIdInOrderByFaturaIdAscRegiaoAscRegimeAscTaxaAscIdAsc(empresa,
                selecionadas.stream().map(Fatura::getId).toList()), FaturaIva::getFaturaId);
        var originais = documentos.findByEmpresaIdAndImportacaoIdInAndDefinitivoTrueOrderByImportacaoIdAscOrdemAsc(empresa,
                selecionadas.stream().map(Fatura::getImportacaoId).toList());
        if (pedido.formato() == FormatoExportacao.ZIP && originais.stream().mapToLong(DocumentoFatura::getTamanho).sum() > limites.maxBytes()) {
            throw new FaturaPedidoException(HttpStatus.UNPROCESSABLE_ENTITY, "LIMITE_EXPORTACAO", "Os originais excedem o limite do ZIP. Divida a seleção.");
        }
        var porImportacao = agrupar(originais, DocumentoFatura::getImportacaoId);

        var lote = exportacoes.save(new ExportacaoFaturas(autorizada, ator, pedido.formato(), filtros, csv, selecionadas.size(), Instant.now()));
        var snapshots = new ArrayList<ExportacaoFaturaItem>(selecionadas.size());
        for (Fatura f : selecionadas) {
            var linhasIva = porFatura.getOrDefault(f.getId(), List.of()).stream().map(FaturaConsultada.Iva::de).toList();
            var docs = porImportacao.getOrDefault(f.getImportacaoId(), List.of()).stream()
                    .map(d -> new LoteContabilistico.Original(d.getId(), d.getOrdem(), d.getTipo(), d.getTamanho(), d.getSha256(), d.getChave()))
                    .toList();
            if (pedido.formato() == FormatoExportacao.ZIP && docs.isEmpty()) {
                throw new FaturaPedidoException(HttpStatus.CONFLICT, "ORIGINAIS_EM_FALTA", "Uma das faturas selecionadas não tem originais arquivados.");
            }
            snapshots.add(new ExportacaoFaturaItem(empresa, lote.getId(), snapshots.size(),
                    new LoteContabilistico.Item(FaturaConsultada.Linha.de(f), linhasIva, docs)));
        }
        itens.saveAll(snapshots);
        return estado(lote);
    }

    private static <T> Map<UUID, List<T>> agrupar(List<T> linhas, Function<T, UUID> chave) {
        return linhas.stream().collect(Collectors.groupingBy(chave));
    }

    @Transactional
    public Map<FormatoExportacao, UUID> paraEnvio(UUID empresa, UUID ator,
                                                 com.aneto.registo_horas_service.faturas.consulta.FiltroFaturas filtro,
                                                 List<Fatura> selecionadas, List<FormatoExportacao> formatos) {
        empresas.autorizar(empresa, ator, EXPORTAR);
        exigirFilaAtiva();
        var resultado = new EnumMap<FormatoExportacao, UUID>(FormatoExportacao.class);
        var linhas = selecionadas.stream().map(FaturaConsultada.Linha::de)
                .collect(Collectors.toMap(FaturaConsultada.Linha::id, Function.identity()));
        ExportacaoFaturas referencia = null;
        for (ExportacaoFaturas existente : exportacoes.findTop25ByEmpresaIdOrderByCriadaEmDescIdDesc(empresa)) {
            if (!formatos.contains(existente.getFormato()) || resultado.containsKey(existente.getFormato())
                    || existente.getQuantidade() != linhas.size() || !existente.getFiltro().inicio().equals(filtro.inicio())
                    || !existente.getFiltro().fim().equals(filtro.fim()) || !reutilizavel(existente)
                    || !existente.getCsv().equals(OpcoesCsv.normalizar(null))) continue;
            var snapshots = itens.findByEmpresaIdAndExportacaoIdOrderByOrdem(empresa, existente.getId());
            if (snapshots.size() == linhas.size()
                    && snapshots.stream().allMatch(item -> mesmaLinha(item.getSnapshot().fatura(), linhas.get(item.getFaturaId())))) {
                referencia = existente;
                resultado.put(existente.getFormato(), existente.getId());
            }
        }
        if (referencia == null) {
            var formato = formatos.getFirst();
            var estado = criar(empresa, ator, new PedidoExportacao(formato, filtro, OrdemFaturas.DATA_ASC,
                    selecionadas.stream().map(Fatura::getId).toList(), null));
            referencia = obter(empresa, estado.id());
            resultado.put(formato, estado.id());
        }
        exigirCapacidade(empresa, formatos.size() - resultado.size(), formatos.size());
        for (FormatoExportacao formato : formatos) {
            if (!resultado.containsKey(formato)) resultado.put(formato, copiar(empresa, ator, referencia, formato));
        }
        return resultado;
    }

    @Transactional
    public Map<FormatoExportacao, UUID> retomarParaEnvio(UUID empresa, UUID ator, Map<FormatoExportacao, UUID> anteriores) {
        empresas.autorizar(empresa, ator, EXPORTAR);
        exigirFilaAtiva();
        var resultado = new EnumMap<FormatoExportacao, UUID>(FormatoExportacao.class);
        var repetir = new EnumMap<FormatoExportacao, ExportacaoFaturas>(FormatoExportacao.class);
        anteriores.forEach((formato, id) -> {
            var lote = obter(empresa, id);
            if (lote.getFormato() != formato) throw indisponivel();
            if (reutilizavel(lote)) resultado.put(formato, id);
            else repetir.put(formato, lote);
        });
        exigirCapacidade(empresa, repetir.size(), anteriores.size());
        repetir.forEach((formato, lote) -> resultado.put(formato, copiar(empresa, ator, lote, formato)));
        return resultado;
    }

    @Transactional(readOnly = true)
    public Estado estadoParaEnvio(UUID empresa, UUID id) {
        return estado(obter(empresa, id));
    }

    @Transactional(readOnly = true)
    public List<LoteContabilistico.Item> snapshotParaEnvio(UUID empresa, UUID id) {
        var lote = obter(empresa, id);
        var selecionadas = itens.findByEmpresaIdAndExportacaoIdOrderByOrdem(empresa, id);
        if (selecionadas.size() != lote.getQuantidade()) throw indisponivel();
        return selecionadas.stream().map(ExportacaoFaturaItem::getSnapshot).toList();
    }

    private UUID copiar(UUID empresa, UUID ator, ExportacaoFaturas origem, FormatoExportacao formato) {
        var dados = snapshotParaEnvio(empresa, origem.getId());
        if (formato == FormatoExportacao.ZIP && (dados.stream().anyMatch(d -> d.originais().isEmpty())
                || dados.stream().flatMap(d -> d.originais().stream()).mapToLong(LoteContabilistico.Original::tamanho).sum() > limites.maxBytes())) {
            throw new FaturaPedidoException(HttpStatus.UNPROCESSABLE_ENTITY, "LIMITE_EXPORTACAO", "A seleção de originais não pode ser exportada num único ZIP.");
        }
        var titular = empresaRepository.bloquearPorId(empresa).orElseThrow(ExportacoesService::indisponivel);
        var novo = exportacoes.save(new ExportacaoFaturas(titular, ator, formato, origem.getFiltro(), origem.getCsv(), dados.size(), Instant.now()));
        var linhas = new ArrayList<ExportacaoFaturaItem>();
        for (var item : dados) linhas.add(new ExportacaoFaturaItem(empresa, novo.getId(), linhas.size(), item));
        itens.saveAll(linhas);
        return novo.getId();
    }

    private boolean reutilizavel(ExportacaoFaturas lote) {
        if (lote.getEstado() == DISPONIVEL) return lote.getExpiraEm().isAfter(Instant.now().plus(Duration.ofHours(1)));
        return (lote.getEstado() == PENDENTE || lote.getEstado() == A_PROCESSAR)
                && lote.getCriadaEm().isAfter(Instant.now().minus(Duration.ofHours(1)));
    }

    private static boolean mesmaLinha(FaturaConsultada.Linha a, FaturaConsultada.Linha b) {
        return b != null && a.id().equals(b.id()) && Objects.equals(a.categoria(), b.categoria());
    }

    private void exigirCapacidade(UUID empresa, int novas, int tamanhoLote) {
        if (novas != 0 && exportacoes.countByEmpresaIdAndEstadoIn(empresa, List.of(PENDENTE, A_PROCESSAR)) + novas
                > Math.max(limites.filaEmpresa(), tamanhoLote)) {
            throw new FaturaPedidoException(HttpStatus.TOO_MANY_REQUESTS, "FILA_EXPORTACAO_CHEIA", "Aguarde os relatórios que já estão em processamento.");
        }
    }

    private void exigirFilaAtiva() {
        if (!limites.enabled()) throw new FaturaPedidoException(HttpStatus.SERVICE_UNAVAILABLE, "EXPORTACOES_DESATIVADAS",
                "A geração de relatórios está desativada neste ambiente.");
    }

    @Transactional(readOnly = true)
    public List<Estado> recentes(UUID empresa, UUID ator) {
        empresas.autorizar(empresa, ator, EXPORTAR);
        return exportacoes.findTop25ByEmpresaIdOrderByCriadaEmDescIdDesc(empresa).stream().map(ExportacoesService::estado).toList();
    }

    @Transactional(readOnly = true)
    public Estado consultar(UUID empresa, UUID id, UUID ator) {
        empresas.autorizar(empresa, ator, EXPORTAR);
        return estado(obter(empresa, id));
    }

    @Transactional(readOnly = true)
    public URI download(UUID empresa, UUID id, UUID ator) {
        empresas.autorizar(empresa, ator, EXPORTAR);
        return downloadParaConvite(empresa, id, null);
    }

    @Transactional(readOnly = true)
    public URI downloadParaConvite(UUID empresa, UUID id, Instant validadeConvite) {
        var lote = obter(empresa, id);
        Instant agora = Instant.now();
        long segundos = lote.getExpiraEm() == null ? 0 : Duration.between(agora, lote.getExpiraEm()).toSeconds();
        if (validadeConvite != null) segundos = Math.min(segundos, Duration.between(agora, validadeConvite).toSeconds());
        if (lote.estadoEm(agora) == EXPIRADA || (lote.getEstado() == DISPONIVEL && segundos < 1)) {
            throw new FaturaPedidoException(HttpStatus.GONE, "RELATORIO_EXPIRADO", "O relatório expirou. Crie uma nova exportação.");
        }
        if (lote.getEstado() != DISPONIVEL) {
            throw new FaturaPedidoException(HttpStatus.CONFLICT, "RELATORIO_INDISPONIVEL", "O relatório ainda não está disponível.");
        }
        return armazenamento.assinarRelatorio(lote.getChave(), nome(lote.getFormato()), Duration.ofSeconds(segundos));
    }

    @Transactional
    public Optional<Reserva> reservar() {
        Instant agora = Instant.now();
        var candidata = exportacoes.proxima(agora);
        if (candidata.isEmpty()) return Optional.empty();
        var lote = candidata.get();
        if (lote.getTentativas() >= 2) {
            lote.falhar("PRAZO_PROCESSAMENTO");
            return Optional.empty();
        }
        UUID reserva = lote.reservar(agora.plus(limites.reservaMinutos(), ChronoUnit.MINUTES));
        return Optional.of(new Reserva(lote.getEmpresaId(), lote.getId(), reserva, lote.getAutor(), lote.getFormato()));
    }

    @Transactional(readOnly = true)
    public LoteContabilistico dados(Reserva reserva, Instant geracao) {
        empresas.autorizar(reserva.empresa(), reserva.ator(), EXPORTAR);
        var lote = obter(reserva.empresa(), reserva.id());
        if (!lote.reservadaPor(reserva.token())) throw indisponivel();
        var linhas = itens.findByEmpresaIdAndExportacaoIdOrderByOrdem(reserva.empresa(), reserva.id());
        if (linhas.size() != lote.getQuantidade()) throw indisponivel();
        return new LoteContabilistico(lote.getId(), lote.getEmpresaNome(), lote.getEmpresaNif(),
                lote.getFiltro().inicio(), lote.getFiltro().fim(), geracao, lote.getCsv(),
                linhas.stream().map(ExportacaoFaturaItem::getSnapshot).toList());
    }

    @Transactional
    public void concluir(Reserva reserva, String chave, Instant gerada) {
        empresas.autorizar(reserva.empresa(), reserva.ator(), EXPORTAR);
        exportacoes.bloquear(reserva.empresa(), reserva.id()).filter(l -> l.reservadaPor(reserva.token()))
                .ifPresent(lote -> lote.concluir(chave, gerada, Instant.now().plus(limites.validadeHoras(), ChronoUnit.HOURS)));
    }

    @Transactional
    public void falhar(Reserva reserva, String codigo) {
        exportacoes.bloquear(reserva.empresa(), reserva.id()).filter(l -> l.reservadaPor(reserva.token()))
                .ifPresent(lote -> lote.falhar(codigo));
    }

    private ExportacaoFaturas obter(UUID empresa, UUID id) {
        return exportacoes.findByEmpresaIdAndId(empresa, id).orElseThrow(ExportacoesService::indisponivel);
    }

    static String nome(FormatoExportacao formato) {
        return "faturas-proact." + formato.extensao();
    }

    private static Estado estado(ExportacaoFaturas lote) {
        return new Estado(lote.getId(), lote.getAutor(), lote.getFormato(), lote.estadoEm(Instant.now()),
                lote.getFiltro().inicio(), lote.getFiltro().fim(), lote.getQuantidade(), lote.getCriadaEm(), lote.getGeradaEm(),
                lote.getExpiraEm(), lote.getErro());
    }

    private static FaturaPedidoException indisponivel() {
        return new FaturaPedidoException(HttpStatus.NOT_FOUND, "EXPORTACAO_INDISPONIVEL", "Exportação indisponível nesta empresa.");
    }
}
