package com.aneto.registo_horas_service.faturas.envios;

import com.aneto.registo_horas_service.faturas.consulta.FaturaConsultada;
import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import com.aneto.registo_horas_service.faturas.exportacao.*;
import com.aneto.registo_horas_service.faturas.modelos.*;
import com.aneto.registo_horas_service.faturas.repository.EmpresaRepository;
import com.aneto.registo_horas_service.faturas.storage.DocumentStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.net.URI;
import java.security.*;
import java.time.*;
import java.util.*;

import static com.aneto.registo_horas_service.faturas.envios.ProvasContabilista.recusado;

@Service
@RequiredArgsConstructor
public class AcessoContabilistaService {
    private final EnviosStore store;
    private final EmpresaRepository empresas;
    private final ExportacoesService exportacoes;
    private final DocumentStorageService armazenamento;
    private final ConfiguracaoContabilistaService configuracao;
    private final ProvasContabilista provas;

    public record Sessao(String token, Instant expiraEm) {
        @Override public String toString() { return "SessaoContabilista"; }
    }
    public record Original(UUID id, String nome, int bytes) {}
    public record Lote(String empresa, LocalDate inicio, LocalDate fim, int faturas, Instant expiraEm,
                       List<FaturaConsultada.Total> totais, List<FormatoExportacao> formatos, List<Original> originais) {}

    @Transactional
    public void pedirCodigo(String token) {
        Instant agora = Instant.now();
        var c = abrir(token, agora, false);
        if (c.getJanelaDesafios() == null || !agora.isBefore(c.getJanelaDesafios().plus(Duration.ofHours(1)))) {
            c.setJanelaDesafios(agora);
            c.setDesafiosNaJanela(0);
        }
        // Cada desafio é válido 10 minutos. O intervalo mínimo entre pedidos é de um minuto.
        if (c.getDesafiosNaJanela() >= 3 || (c.getDesafioExpira() != null
                && agora.isBefore(c.getDesafioExpira().minus(Duration.ofMinutes(9))))) {
            throw new FaturaPedidoException(HttpStatus.TOO_MANY_REQUESTS, "AGUARDE_CODIGO", "Aguarde antes de pedir outro código.");
        }
        Instant expira = menor(agora.plus(Duration.ofMinutes(10)), c.getExpiraEm());
        var m = ConfiguracaoContabilistaService.novoEmail(c.getEmpresaId(), c.getDestinatarioId(), c.getId(),
                EnvioOutbox.Tipo.CODIGO, agora, expira);
        store.inserir(m);
        c.setDesafioId(m.getId());
        c.setDesafioHash(provas.hash(provas.codigo(m.getId())));
        c.setDesafioExpira(expira);
        c.setTentativasCodigo(0);
        c.setDesafiosNaJanela(c.getDesafiosNaJanela() + 1);
        configuracao.auditar(c.getEmpresaId(), c.getEnvioId(), c.getDestinatarioId(), null, "CODIGO_PEDIDO", Map.of());
    }

    @Transactional(noRollbackFor = FaturaPedidoException.class)
    public Sessao confirmarCodigo(String token, String codigo) {
        Instant agora = Instant.now();
        var c = abrir(token, agora, false);
        if (c.getDesafioHash() == null || c.getDesafioExpira() == null || !agora.isBefore(c.getDesafioExpira())) throw recusado();
        if (c.getTentativasCodigo() >= 5) {
            throw new FaturaPedidoException(HttpStatus.TOO_MANY_REQUESTS, "LIMITE_CODIGO", "O limite de tentativas foi atingido. Peça outro código.");
        }
        c.setTentativasCodigo(c.getTentativasCodigo() + 1);
        if (codigo == null || !codigo.matches("[0-9]{8}") || !provas.confere(c.getDesafioHash(), codigo)) throw recusado();
        c.setDesafioHash(null);
        c.setDesafioId(null);
        String sessao = provas.novaSessao(c.getId());
        Instant expira = menor(agora.plus(Duration.ofMinutes(20)), c.getExpiraEm());
        c.setSessaoHash(provas.hash(sessao));
        c.setSessaoExpira(expira);
        if (c.getPrimeiroAcesso() == null) c.setPrimeiroAcesso(agora);
        configuracao.auditar(c.getEmpresaId(), c.getEnvioId(), c.getDestinatarioId(), null, "ACESSO_VERIFICADO", Map.of());
        return new Sessao(sessao, expira);
    }

    @Transactional
    public Lote lote(String sessao) {
        var c = abrir(sessao, Instant.now(), true);
        var envio = store.envio(c.getEmpresaId(), c.getEnvioId(), false);
        var dados = snapshot(envio);
        var originais = new ArrayList<Original>();
        for (var item : dados) {
            for (var doc : item.originais()) {
                originais.add(new Original(doc.id(), item.fatura().numero() + " · original " + (doc.ordem() + 1), doc.tamanho()));
            }
        }
        String empresa = empresas.findById(c.getEmpresaId()).orElseThrow(ProvasContabilista::recusado).getDenominacao();
        return new Lote(empresa, envio.getInicio(), envio.getFim(), dados.size(), c.getSessaoExpira(),
                envio.getTotais(), List.copyOf(envio.getRelatorios().keySet()), originais);
    }

    @Transactional
    public URI relatorio(String sessao, FormatoExportacao formato) {
        Instant agora = Instant.now();
        var c = abrir(sessao, agora, true);
        var envio = store.envio(c.getEmpresaId(), c.getEnvioId(), false);
        UUID id = envio.getRelatorios().get(formato);
        if (id == null) throw ConfiguracaoContabilistaService.naoEncontrado();
        var url = exportacoes.downloadParaConvite(c.getEmpresaId(), id, menor(c.getExpiraEm(), c.getSessaoExpira()));
        auditar(c, agora, "RELATORIO_ACEDIDO", Map.of("formato", formato.name()));
        return url;
    }

    @Transactional
    public URI original(String sessao, UUID id) {
        Instant agora = Instant.now();
        var c = abrir(sessao, agora, true);
        var envio = store.envio(c.getEmpresaId(), c.getEnvioId(), false);
        var doc = snapshot(envio).stream().flatMap(i -> i.originais().stream()).filter(d -> d.id().equals(id))
                .findFirst().orElseThrow(ConfiguracaoContabilistaService::naoEncontrado);
        verificar(doc);
        long segundos = Duration.between(Instant.now(), menor(c.getExpiraEm(), c.getSessaoExpira())).toSeconds();
        if (segundos < 1) throw recusado();
        var url = armazenamento.assinarOriginal(doc.chave(), Duration.ofSeconds(segundos));
        auditar(c, agora, "ORIGINAL_ACEDIDO", Map.of("documento", id.toString()));
        return url;
    }

    private EnvioConvite abrir(String token, Instant agora, boolean sessao) {
        var c = store.convite(provas.seletor(token), true);
        if (c == null || c.getRevogadoEm() != null || c.getExpiraEm() == null || !agora.isBefore(c.getExpiraEm())
                || !provas.confere(sessao ? c.getSessaoHash() : c.getTokenHash(), token)
                || (sessao && (c.getSessaoExpira() == null || !agora.isBefore(c.getSessaoExpira())))) throw recusado();
        var d = store.destinatario(c.getEmpresaId(), c.getDestinatarioId(), false);
        var envio = store.envio(c.getEmpresaId(), c.getEnvioId(), false);
        if (!EnvioContabilistaService.verificado(c, d) || envio == null || envio.getEstado() != EnvioContabilista.Estado.EM_ENVIO) throw recusado();
        return c;
    }

    private List<LoteContabilistico.Item> snapshot(EnvioContabilista envio) {
        UUID id = envio.getRelatorios().values().stream().findFirst().orElseThrow(ProvasContabilista::recusado);
        return exportacoes.snapshotParaEnvio(envio.getEmpresaId(), id);
    }

    private void auditar(EnvioConvite c, Instant agora, String acao, Map<String, String> dados) {
        c.setUltimoDownload(agora);
        configuracao.auditar(c.getEmpresaId(), c.getEnvioId(), c.getDestinatarioId(), null, acao, dados);
    }

    private void verificar(LoteContabilistico.Original doc) {
        try (var entrada = armazenamento.abrirOriginal(doc.chave(), doc.tamanho())) {
            var hash = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[65536];
            int resto = doc.tamanho();
            while (resto > 0) {
                int n = entrada.read(buffer, 0, Math.min(buffer.length, resto));
                if (n < 0) break;
                hash.update(buffer, 0, n);
                resto -= n;
            }
            if (resto != 0 || entrada.read() != -1 || !HexFormat.of().formatHex(hash.digest()).equals(doc.sha256())) {
                throw new DocumentStorageService.StorageException("O original falhou a verificação de integridade.");
            }
        } catch (IOException erro) {
            throw new DocumentStorageService.StorageException("O original está temporariamente indisponível.");
        } catch (NoSuchAlgorithmException erro) { throw new IllegalStateException(erro); }
    }

    private static Instant menor(Instant a, Instant b) { return a.isBefore(b) ? a : b; }
}
