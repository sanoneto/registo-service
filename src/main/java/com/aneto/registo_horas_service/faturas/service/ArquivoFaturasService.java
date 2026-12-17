package com.aneto.registo_horas_service.faturas.service;

import com.aneto.registo_horas_service.faturas.config.FaturaLimites;
import com.aneto.registo_horas_service.faturas.dto.ExtracaoFiscal;
import com.aneto.registo_horas_service.faturas.dto.FaturaFiscal;
import com.aneto.registo_horas_service.faturas.dto.ImportacaoResponse;
import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import com.aneto.registo_horas_service.faturas.modelos.*;
import com.aneto.registo_horas_service.faturas.repository.*;
import com.aneto.registo_horas_service.faturas.service.DocumentosFiscais.Ficheiro;
import com.aneto.registo_horas_service.faturas.service.DocumentosFiscais.ModoExtracao;
import com.aneto.registo_horas_service.faturas.storage.DocumentStorageService;
import com.aneto.registo_horas_service.faturas.storage.DocumentStorageService.StorageException;
import lombok.RequiredArgsConstructor;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static com.aneto.registo_horas_service.faturas.modelos.AuditoriaFatura.Acao;
import static com.aneto.registo_horas_service.faturas.modelos.ImportacaoFatura.Estado;
import static com.aneto.registo_horas_service.faturas.modelos.PermissaoEmpresa.CONSULTAR;
import static com.aneto.registo_horas_service.faturas.modelos.PermissaoEmpresa.VALIDAR;
import static com.aneto.registo_horas_service.faturas.service.DocumentosFiscais.sha256;

@Service
@RequiredArgsConstructor
public class ArquivoFaturasService {
    private final EmpresaService empresas;
    private final ImportacaoFaturaRepository importacoes;
    private final DocumentoFaturaRepository documentos;
    private final FaturaRepository faturas;
    private final FaturaIvaRepository iva;
    private final AuditoriaFaturaRepository auditoria;
    private final DocumentStorageService armazenamento;
    private final DocumentosFiscais analise;
    private final DadosFiscais fiscal;
    private final FaturaLimites limites;
    private final TransactionTemplate transacoes;
    private final ObjectMapper json;

    public ImportacaoResponse importar(UUID empresa, UUID ator, List<MultipartFile> itens, String qr) {
        empresas.autorizar(empresa, ator, VALIDAR);
        List<Ficheiro> ficheiros = analise.inspecionar(analise.lerUploads(itens, true));
        var extracao = sugestaoQr(qr);
        UUID id = Objects.requireNonNull(transacoes.execute(status -> {
            empresas.autorizar(empresa, ator, VALIDAR);
            var importacao = importacoes.save(new ImportacaoFatura(empresa, ator, extracao));
            for (int i = 0; i < ficheiros.size(); i++) {
                Ficheiro ficheiro = ficheiros.get(i);
                documentos.save(new DocumentoFatura(empresa, importacao.getId(), i, ficheiro.tipo(),
                        ficheiro.paginas(), ficheiro.original().length, ficheiro.sha256()));
            }
            auditar(importacao, null, ator, Acao.IMPORTADA);
            return importacao.getId();
        }));
        return processar(empresa, id, ator, indexar(ficheiros.stream().map(Ficheiro::original).toList()), ModoExtracao.AUTOMATICA, null);
    }

    public ImportacaoResponse retomar(UUID empresa, UUID id, UUID ator, List<MultipartFile> itens) {
        empresas.autorizar(empresa, ator, VALIDAR);
        return processar(empresa, id, ator, indexar(analise.lerUploads(itens, false)), ModoExtracao.AUTOMATICA, null);
    }

    public ImportacaoResponse repetirExtracao(UUID empresa, UUID id, UUID ator, ModoExtracao modo, String qr) {
        return processar(empresa, id, ator, Map.of(), modo, qr);
    }

    @Transactional
    public void eliminar(UUID empresa, UUID id, UUID ator) {
        empresas.autorizar(empresa, ator, VALIDAR);
        var importacao = bloquear(empresa, id);
        if (importacao.getEstado() == Estado.ELIMINADA) return;
        exigirRascunho(importacao);
        docs(empresa, id).forEach(doc -> doc.retirar(Instant.now()));
        importacao.eliminar();
        auditar(importacao, null, ator, Acao.ELIMINADA);
    }

    public ImportacaoResponse substituir(UUID empresa, UUID id, UUID documento, UUID ator, MultipartFile novo, String qr) {
        empresas.autorizar(empresa, ator, VALIDAR);
        var ficheiro = analise.inspecionar(analise.lerUploads(List.of(novo), true)).getFirst();
        UUID substituto = Objects.requireNonNull(transacoes.execute(status -> {
            empresas.autorizar(empresa, ator, VALIDAR);
            exigirRascunho(bloquear(empresa, id));
            var atual = validarSubstituicao(empresa, id, documento, ficheiro);
            var doc = new DocumentoFatura(empresa, id, atual.getOrdem(), ficheiro.tipo(), ficheiro.paginas(),
                    ficheiro.original().length, ficheiro.sha256());
            // A reserva é confirmada antes do PUT. Uma falha ou reinício deixa a chave disponível para limpeza.
            doc.retirar(Instant.now().plus(Duration.ofMinutes(10)));
            return documentos.save(doc).getId();
        }));
        return Objects.requireNonNull(transacoes.execute(status -> {
            empresas.autorizar(empresa, ator, VALIDAR);
            var importacao = bloquear(empresa, id);
            exigirRascunho(importacao);
            var atual = validarSubstituicao(empresa, id, documento, ficheiro);
            var doc = documentos.bloquear(empresa, id, substituto).orElseThrow(ArquivoFaturasService::naoEncontrado);
            if (doc.getLimparApos() == null) throw naoEncontrado();
            armazenamento.guardar(doc.getChave(), doc.getTipo(), ficheiro.original());
            verificarOriginal(doc);
            atual.retirar(Instant.now());
            documentos.flush();
            doc.ativarSubstituto();
            auditar(importacao, atual.getId(), ator, Acao.DOCUMENTO_SUBSTITUIDO);
            var sugestao = sugestaoQr(qr);
            importacao.prepararSubstituicao(sugestao);
            return analisar(empresa, id, ator, Map.of(), importacao, sugestao, ModoExtracao.AUTOMATICA);
        }));
    }

    private DocumentoFatura validarSubstituicao(UUID empresa, UUID id, UUID documento, Ficheiro ficheiro) {
        var associados = docs(empresa, id);
        var atual = associados.stream().filter(doc -> doc.getId().equals(documento)).findFirst()
                .orElseThrow(ArquivoFaturasService::naoEncontrado);
        var restantes = associados.stream().filter(doc -> !doc.getId().equals(documento)).toList();
        if (restantes.stream().anyMatch(doc -> doc.getSha256().equals(ficheiro.sha256()))) {
            throw FaturaPedidoException.invalido("Já existe uma página com este conteúdo na importação.");
        }
        if (restantes.stream().mapToInt(DocumentoFatura::getPaginas).sum() + ficheiro.paginas() > limites.paginas()
                || restantes.stream().mapToLong(DocumentoFatura::getTamanho).sum() + ficheiro.original().length > limites.bytesImportacao()) {
            throw FaturaPedidoException.invalido("A substituição excede os limites de páginas ou tamanho da importação.");
        }
        return atual;
    }

    @Transactional(readOnly = true)
    public List<ImportacaoResponse> recentes(UUID empresa, UUID ator) {
        empresas.autorizar(empresa, ator, CONSULTAR);
        return importacoes.findTop25ByEmpresaIdAndEstadoNotOrderByCriadaEmDescIdDesc(empresa, Estado.ELIMINADA)
                .stream().map(i -> vista(i, List.of())).toList();
    }

    @Transactional(readOnly = true)
    public ImportacaoResponse consultar(UUID empresa, UUID id, UUID ator) {
        empresas.autorizar(empresa, ator, CONSULTAR);
        return vistaComHistorico(obter(empresa, id), docs(empresa, id));
    }

    private ImportacaoResponse processar(UUID empresa, UUID id, UUID ator, Map<String, byte[]> originais,
                                        ModoExtracao modo, String qr) {
        return Objects.requireNonNull(transacoes.execute(status -> {
            empresas.autorizar(empresa, ator, VALIDAR);
            ImportacaoFatura importacao = bloquear(empresa, id);
            if (importacao.getEstado() == Estado.CONFIRMADA && modo == ModoExtracao.AUTOMATICA) {
                return vista(importacao, docs(empresa, id));
            }
            exigirRascunho(importacao);
            var anterior = importacao.getExtracao();
            var sugestao = sugestaoQr(qr);
            var fontes = new ArrayList<>(anterior.fontes().stream()
                    .filter(f -> switch (modo) {
                        case AUTOMATICA -> "QR".equals(f.origem());
                        case QR -> sugestao.fontes().isEmpty() || !"QR".equals(f.origem());
                        case OCR -> true;
                    }).toList());
            fontes.addAll(sugestao.fontes());
            var avisos = new ArrayList<>(sugestao.avisos());
            anterior.avisos().stream().filter(a -> a.startsWith("O QR fornecido")).forEach(avisos::add);
            return analisar(empresa, id, ator, originais, importacao, new ExtracaoFiscal(fontes, avisos), modo);
        }));
    }

    private ImportacaoResponse analisar(UUID empresa, UUID id, UUID ator, Map<String, byte[]> originais,
                                        ImportacaoFatura importacao, ExtracaoFiscal inicial, ModoExtracao modo) {
        List<DocumentoFatura> associados = docs(empresa, id);
        if (!associados.stream().map(DocumentoFatura::getSha256).collect(java.util.stream.Collectors.toSet())
                .containsAll(originais.keySet())) {
            throw FaturaPedidoException.invalido("Para retomar, selecione os mesmos originais da importação.");
        }
        List<Ficheiro> arquivados = new ArrayList<>();
        for (DocumentoFatura doc : associados) {
            try {
                byte[] recebido = originais.get(doc.getSha256());
                if (recebido != null) armazenamento.guardar(doc.getChave(), doc.getTipo(), recebido);
                byte[] verificado = verificarOriginal(doc);
                doc.arquivar();
                arquivados.add(new Ficheiro(verificado, doc.getTipo(), doc.getPaginas(), doc.getSha256()));
            } catch (StorageException erro) {
                doc.arquivoIncompleto();
                if (importacao.getEstado() != Estado.ARQUIVO_INCOMPLETO) {
                    importacao.arquivoIncompleto();
                    auditar(importacao, doc.getId(), ator, Acao.ARQUIVO_INCOMPLETO);
                }
                return vista(importacao, associados);
            }
        }
        importacao.rever(analise.extrair(inicial, arquivados, modo));
        auditar(importacao, null, ator, Acao.EM_REVISAO);
        return vistaComHistorico(importacao, associados);
    }

    @Transactional
    public ImportacaoResponse confirmar(UUID empresa, UUID id, UUID ator, FaturaFiscal pedido) {
        empresas.autorizar(empresa, ator, VALIDAR);
        ImportacaoFatura importacao = bloquear(empresa, id);
        if (importacao.getEstado() == Estado.ELIMINADA) throw naoEncontrado();
        List<DocumentoFatura> associados = docs(empresa, id);
        FaturaFiscal dados = fiscal.normalizar(pedido);
        String assinatura = assinaturaConfirmacao(dados);
        if (importacao.getEstado() == Estado.CONFIRMADA) {
            var existente = faturas.findByEmpresaIdAndImportacaoId(empresa, id).orElseThrow(ArquivoFaturasService::naoEncontrado);
            if (!existente.getConfirmacaoSha256().equals(assinatura)) {
                throw new FaturaPedidoException(HttpStatus.CONFLICT, "JA_CONFIRMADA", "A importação já foi confirmada com outros dados.");
            }
            return vista(importacao, associados);
        }
        if (importacao.getEstado() != Estado.EM_REVISAO || associados.isEmpty()
                || associados.stream().anyMatch(doc -> !doc.isArquivado())) {
            throw new FaturaPedidoException(HttpStatus.CONFLICT, "ARQUIVO_INCOMPLETO", "Retome o arquivo dos originais antes de confirmar.");
        }
        for (DocumentoFatura doc : associados) verificarOriginal(doc);
        var fatura = faturas.saveAndFlush(new Fatura(empresa, id, ator, dados,
                DadosFiscais.numeroNormalizado(dados.tipo(), dados.numero()), assinatura));
        for (var parcela : dados.parcelas()) iva.save(new FaturaIva(empresa, fatura.getId(), parcela));
        associados.forEach(DocumentoFatura::confirmar);
        importacao.confirmar(fatura.getId());
        auditar(importacao, null, ator, Acao.CONFIRMADA);
        return vista(importacao, associados);
    }

    @Transactional(readOnly = true)
    public byte[] previsualizar(UUID empresa, UUID importacao, UUID documento, UUID ator, int pagina) {
        empresas.autorizar(empresa, ator, CONSULTAR);
        DocumentoFatura doc = documento(empresa, importacao, documento);
        return analise.previsualizar(new Ficheiro(verificarOriginal(doc), doc.getTipo(), doc.getPaginas(), doc.getSha256()), pagina);
    }

    @Transactional
    public URI download(UUID empresa, UUID id, UUID documento, UUID ator) {
        empresas.autorizar(empresa, ator, CONSULTAR);
        DocumentoFatura doc = documento(empresa, id, documento);
        verificarOriginal(doc);
        URI url = armazenamento.assinarDownload(doc.getChave());
        auditar(obter(empresa, id), documento, ator, Acao.DOWNLOAD_AUTORIZADO);
        return url;
    }

    private DocumentoFatura documento(UUID empresa, UUID id, UUID documento) {
        obter(empresa, id);
        return documentos.findByEmpresaIdAndImportacaoIdAndIdAndRetiradoEmIsNull(empresa, id, documento)
                .filter(DocumentoFatura::isArquivado).orElseThrow(ArquivoFaturasService::naoEncontrado);
    }

    private byte[] verificarOriginal(DocumentoFatura doc) {
        return armazenamento.ler(doc.getChave(), doc.getTamanho())
                .filter(bytes -> bytes.length == doc.getTamanho() && sha256(bytes).equals(doc.getSha256()))
                .orElseThrow(() -> new StorageException("O original está em falta ou falhou a verificação de integridade."));
    }

    private String assinaturaConfirmacao(FaturaFiscal dados) {
        try {
            return sha256(json.writeValueAsBytes(dados));
        } catch (JsonProcessingException erro) {
            throw new IllegalStateException("Falha ao validar a confirmação da fatura.", erro);
        }
    }

    private static Map<String, byte[]> indexar(List<byte[]> originais) {
        Map<String, byte[]> resultado = new HashMap<>();
        for (byte[] bytes : originais) resultado.putIfAbsent(sha256(bytes), bytes);
        return resultado;
    }

    private ImportacaoFatura obter(UUID empresa, UUID id) {
        return importacoes.findByEmpresaIdAndId(empresa, id).filter(i -> i.getEstado() != Estado.ELIMINADA)
                .orElseThrow(ArquivoFaturasService::naoEncontrado);
    }

    private ImportacaoFatura bloquear(UUID empresa, UUID id) {
        return importacoes.bloquear(empresa, id).orElseThrow(ArquivoFaturasService::naoEncontrado);
    }

    private List<DocumentoFatura> docs(UUID empresa, UUID id) {
        return documentos.findByEmpresaIdAndImportacaoIdAndRetiradoEmIsNullOrderByOrdem(empresa, id);
    }

    private ExtracaoFiscal sugestaoQr(String qr) {
        var fonte = fiscal.qr(qr);
        return new ExtracaoFiscal(fonte == null ? List.of() : List.of(fonte),
                fonte == null && qr != null && !qr.isBlank()
                        ? List.of("O QR fornecido não corresponde a uma fatura suportada.") : List.of());
    }

    private static void exigirRascunho(ImportacaoFatura importacao) {
        if (importacao.getEstado() == Estado.ELIMINADA) throw naoEncontrado();
        if (importacao.getEstado() == Estado.CONFIRMADA || importacao.getFaturaId() != null) {
            throw new FaturaPedidoException(HttpStatus.CONFLICT, "JA_CONFIRMADA",
                    "Uma fatura confirmada fica preservada no arquivo fiscal.");
        }
    }

    private void auditar(ImportacaoFatura importacao, UUID documento, UUID ator, Acao acao) {
        auditoria.save(new AuditoriaFatura(importacao.getEmpresaId(), importacao.getId(), documento, ator, acao));
    }

    private ImportacaoResponse vistaComHistorico(ImportacaoFatura importacao, List<DocumentoFatura> documentos) {
        var vista = vista(importacao, documentos);
        if (vista.estado() != Estado.EM_REVISAO) return vista;

        var fontes = vista.extracao().fontes();
        var fontesQr = fontes.stream().filter(fonte -> "QR".equals(fonte.origem())).toList();
        var identidade = fontesQr.isEmpty() ? fontes : fontesQr;
        var nifs = identidade.stream().map(fonte -> fonte.campos().get("nifEmitente"))
                .filter(Objects::nonNull).distinct().limit(2).toList();
        if (nifs.size() != 1 || !nifs.getFirst().matches("[0-9]{9}")) return vista;

        var paises = identidade.stream().map(fonte -> fonte.campos().get("paisEmitente"))
                .filter(Objects::nonNull).distinct().limit(2).toList();
        if (!paises.isEmpty() && !paises.equals(List.of("PT"))) return vista;

        String nif = nifs.getFirst();
        var nomes = faturas.nomesRecentesDoEmitente(importacao.getEmpresaId(), "PT", nif, PageRequest.of(0, 1));
        if (nomes.isEmpty()) return vista;
        var sugestoes = new ArrayList<>(fontes);
        sugestoes.add(new ExtracaoFiscal.Fonte("HISTORICO",
                Map.of("nifEmitente", nif, "nomeEmitente", nomes.getFirst()), List.of()));
        var extracao = new ExtracaoFiscal(List.copyOf(sugestoes), vista.extracao().avisos());
        return new ImportacaoResponse(vista.id(), vista.estado(), vista.faturaId(), vista.criadaEm(), extracao, vista.documentos());
    }

    private static ImportacaoResponse vista(ImportacaoFatura i, List<DocumentoFatura> documentos) {
        List<ImportacaoResponse.Documento> docs = documentos.stream()
                .map(d -> new ImportacaoResponse.Documento(d.getId(), d.getTipo(), d.getPaginas(), d.isArquivado())).toList();
        return new ImportacaoResponse(i.getId(), i.getEstado(), i.getFaturaId(), i.getCriadaEm(), i.getExtracao(), docs);
    }

    private static FaturaPedidoException naoEncontrado() {
        return new FaturaPedidoException(HttpStatus.NOT_FOUND, "NAO_ENCONTRADO", "Importação ou documento indisponível.");
    }
}
