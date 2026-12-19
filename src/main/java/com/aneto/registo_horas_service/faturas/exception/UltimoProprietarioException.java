package com.aneto.registo_horas_service.faturas.exception;

public class UltimoProprietarioException extends RuntimeException {
    public UltimoProprietarioException() {
        super("A empresa deve ter pelo menos um proprietário ativo.");
    }
}
