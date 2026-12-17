package com.aneto.registo_horas_service.faturas.exception;

import com.aneto.registo_horas_service.faturas.controller.ArquivoFaturasController;
import com.aneto.registo_horas_service.faturas.controller.ConsultaFaturasController;
import com.aneto.registo_horas_service.faturas.controller.ExportacoesFaturasController;
import org.springframework.validation.BindException;
import com.aneto.registo_horas_service.faturas.storage.DocumentStorageService.StorageException;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.util.Set;

@Order(0)
@RestControllerAdvice(assignableTypes = {ArquivoFaturasController.class, ConsultaFaturasController.class, ExportacoesFaturasController.class})
public class ArquivoFaturasExceptionHandler {
    private static final Set<String> DUPLICADOS = Set.of("uq_faturas_identidade", "uq_faturas_atcud", "uq_faturas_documento_sha256");

    @ExceptionHandler(FaturaPedidoException.class)
    ProblemDetail tratar(FaturaPedidoException erro) {
        return problema(erro.getEstado(), erro.getCodigo(), erro.getMessage());
    }

    @ExceptionHandler(StorageException.class)
    ProblemDetail tratar(StorageException erro) {
        return problema(HttpStatus.SERVICE_UNAVAILABLE, "ARQUIVO_INDISPONIVEL", erro.getMessage());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ProblemDetail uploadExcedido() {
        return problema(HttpStatus.PAYLOAD_TOO_LARGE, "LIMITE_FICHEIROS", "Tamanho máximo da importação excedido.");
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class, BindException.class, MissingServletRequestPartException.class})
    ProblemDetail invalido() {
        return problema(HttpStatus.BAD_REQUEST, "PEDIDO_INVALIDO", "Verifique os identificadores e os dados da fatura.");
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    ProblemDetail persistencia(RuntimeException erro) {
        for (Throwable causa = erro; causa != null; causa = causa.getCause()) {
            if (causa instanceof ConstraintViolationException violacao && violacao.getConstraintName() != null
                    && DUPLICADOS.contains(violacao.getConstraintName())) {
                return problema(HttpStatus.CONFLICT, "FATURA_DUPLICADA", "Já existe uma fatura com a mesma identificação ou original nesta empresa.");
            }
        }
        return problema(HttpStatus.SERVICE_UNAVAILABLE, "PERSISTENCIA_INDISPONIVEL", "Operação temporariamente indisponível.");
    }

    private ProblemDetail problema(HttpStatus estado, String codigo, String mensagem) {
        var resposta = ProblemDetail.forStatusAndDetail(estado, mensagem);
        resposta.setProperty("code", codigo);
        return resposta;
    }
}
