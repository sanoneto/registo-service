package com.aneto.registo_horas_service.faturas.consulta;

import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import com.aneto.registo_horas_service.faturas.modelos.AuditoriaFatura;
import com.aneto.registo_horas_service.faturas.modelos.DocumentoFatura;
import com.aneto.registo_horas_service.faturas.modelos.Fatura;
import com.aneto.registo_horas_service.faturas.repository.*;
import com.aneto.registo_horas_service.faturas.service.EmpresaService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.UUID;

import static com.aneto.registo_horas_service.faturas.consulta.FaturaConsultada.*;
import static com.aneto.registo_horas_service.faturas.consulta.ConsultaFaturasRepository.especificacao;
import static com.aneto.registo_horas_service.faturas.modelos.PermissaoEmpresa.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ConsultaFaturasService {
    private final FaturaRepository faturas;
    private final EmpresaRepository empresaRepository;
    private final EmpresaService empresas;
    private final FaturaIvaRepository iva;
    private final DocumentoFaturaRepository documentos;
    private final ConsultaFaturasRepository consultas;
    private final AuditoriaFaturaRepository auditoria;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Resultado consultar(UUID empresa, UUID ator, FiltroFaturas pedido, int pagina, int tamanho, OrdemFaturas ordem) {
        empresas.autorizar(empresa, ator, CONSULTAR);
        if (pagina < 0 || pagina > 100_000 || tamanho < 1 || tamanho > 100) {
            throw FaturaPedidoException.invalido("Paginação inválida.");
        }
        var filtros = especificacao(empresa, pedido.validar());
        var ordenacao = ordem == null ? OrdemFaturas.DATA_DESC : ordem;
        var dados = faturas.findAll(filtros, PageRequest.of(pagina, tamanho, ordenacao.sort()));
        var resultado = new Pagina(dados.getContent().stream().map(Linha::de).toList(), dados.getTotalElements(),
                pagina, tamanho, dados.getTotalPages());
        return new Resultado(resultado, consultas.totais(filtros));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Totais totais(UUID empresa, UUID ator, FiltroFaturas pedido) {
        empresas.autorizar(empresa, ator, CONSULTAR);
        return consultas.totais(especificacao(empresa, pedido.validar()));
    }

    public Detalhe detalhe(UUID empresa, UUID ator, UUID id) {
        empresas.autorizar(empresa, ator, CONSULTAR);
        Fatura fatura = obter(empresa, id);
        return new Detalhe(Linha.de(fatura), iva.findByEmpresaIdAndFaturaIdOrderByRegiaoAscRegimeAscTaxaAscIdAsc(empresa, id)
                .stream().map(Iva::de).toList(), documentos.findByEmpresaIdAndImportacaoIdAndRetiradoEmIsNullOrderByOrdem(empresa, fatura.getImportacaoId())
                .stream().filter(DocumentoFatura::isDefinitivo).map(Documento::de).toList());
    }

    @Transactional
    public Linha classificar(UUID empresa, UUID ator, UUID id, String categoria) {
        empresas.autorizar(empresa, ator, VALIDAR);
        empresaRepository.bloquearPorId(empresa).orElseThrow(ConsultaFaturasService::indisponivel);
        empresas.autorizar(empresa, ator, VALIDAR);
        String nova = FiltroFaturas.texto(categoria, 80);
        Fatura fatura = faturas.bloquearPorEmpresaEId(empresa, id).orElseThrow(ConsultaFaturasService::indisponivel);
        if (!Objects.equals(fatura.getCategoria(), nova)) {
            fatura.classificar(nova);
            auditoria.save(new AuditoriaFatura(empresa, fatura.getImportacaoId(), null, ator, AuditoriaFatura.Acao.CATEGORIA_ALTERADA));
        }
        return Linha.de(fatura);
    }

    public UUID importacao(UUID empresa, UUID ator, UUID id) {
        empresas.autorizar(empresa, ator, CONSULTAR);
        return obter(empresa, id).getImportacaoId();
    }

    private Fatura obter(UUID empresa, UUID id) {
        return faturas.findByEmpresaIdAndId(empresa, id).orElseThrow(ConsultaFaturasService::indisponivel);
    }

    private static FaturaPedidoException indisponivel() {
        return new FaturaPedidoException(HttpStatus.NOT_FOUND, "FATURA_INDISPONIVEL", "Fatura indisponível nesta empresa.");
    }
}
