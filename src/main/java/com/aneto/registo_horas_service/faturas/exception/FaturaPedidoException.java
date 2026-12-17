package com.aneto.registo_horas_service.faturas.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public class FaturaPedidoException extends RuntimeException {
    private final HttpStatus estado;
    private final String codigo;

    public FaturaPedidoException(HttpStatus estado, String codigo, String mensagem) {
        super(mensagem);
        this.estado = estado;
        this.codigo = codigo;
    }

    public static FaturaPedidoException invalido(String mensagem) {
        return new FaturaPedidoException(HttpStatus.BAD_REQUEST, "PEDIDO_INVALIDO", mensagem);
    }
}
