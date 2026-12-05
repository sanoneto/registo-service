package com.aneto.registo_horas_service.planos.dto;

import java.util.Set;

public record PatologiaInferida(String categorias, Set<String> termosEncontrados) {
}
