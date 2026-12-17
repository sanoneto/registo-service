package com.aneto.registo_horas_service.faturas.exception;

import com.aneto.registo_horas_service.faturas.controller.EmpresaController;
import com.aneto.registo_horas_service.faturas.controller.AprovisionamentoEmpresaController;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@Order(0)
@RestControllerAdvice(assignableTypes = {EmpresaController.class, AprovisionamentoEmpresaController.class})
public class EmpresaExceptionHandler {

    @ExceptionHandler(FaturaPedidoException.class)
    ProblemDetail tratarAprovisionamento(FaturaPedidoException erro) {
        ProblemDetail resposta = ProblemDetail.forStatusAndDetail(erro.getEstado(), erro.getMessage());
        resposta.setProperty("code", erro.getCodigo());
        return resposta;
    }

    @ExceptionHandler(UltimoProprietarioException.class)
    ProblemDetail tratarUltimoProprietario(UltimoProprietarioException erro) {
        ProblemDetail resposta = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, erro.getMessage());
        resposta.setProperty("code", "ULTIMO_PROPRIETARIO");
        return resposta;
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MethodArgumentNotValidException.class})
    ProblemDetail tratarPedidoInvalido() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Identificador ou dados inválidos.");
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    ProblemDetail tratarFalhaPersistencia() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "Operação temporariamente indisponível.");
    }
}
