package com.aneto.registo_horas_service.faturas.envios;

import com.aneto.registo_horas_service.faturas.exception.FaturaPedidoException;
import com.aneto.registo_horas_service.faturas.storage.DocumentStorageService;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@Order(0)
@RestControllerAdvice(assignableTypes = {EnviosContabilistaController.class, PortalContabilistaController.class, EmailContabilistaInternoController.class})
public class EnviosExceptionHandler {
    @ExceptionHandler(FaturaPedidoException.class)
    ResponseEntity<ProblemDetail> pedido(FaturaPedidoException e) { return resposta(e.getEstado(), e.getCodigo(), e.getMessage()); }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ProblemDetail> proibido() { return resposta(HttpStatus.FORBIDDEN, "SEM_PERMISSAO", "Acesso não autorizado nesta empresa."); }

    @ExceptionHandler(BadCredentialsException.class)
    ResponseEntity<ProblemDetail> autenticacao() { return resposta(HttpStatus.UNAUTHORIZED, "SEM_IDENTIDADE", "Autenticação necessária."); }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentNotValidException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<ProblemDetail> invalidos() { return resposta(HttpStatus.BAD_REQUEST, "PEDIDO_INVALIDO", "Verifique os dados do pedido."); }

    @ExceptionHandler({DocumentStorageService.StorageException.class, DataAccessException.class, TransactionException.class})
    ResponseEntity<ProblemDetail> indisponivel() {
        return resposta(HttpStatus.SERVICE_UNAVAILABLE, "SERVICO_INDISPONIVEL", "O serviço está temporariamente indisponível.");
    }

    private static ResponseEntity<ProblemDetail> resposta(HttpStatus estado, String codigo, String mensagem) {
        var detalhe = ProblemDetail.forStatusAndDetail(estado, mensagem);
        detalhe.setProperty("code", codigo);
        return ResponseEntity.status(estado).cacheControl(CacheControl.noStore()).header("Referrer-Policy", "no-referrer").body(detalhe);
    }
}
