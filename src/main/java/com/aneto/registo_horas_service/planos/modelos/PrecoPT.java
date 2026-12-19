package com.aneto.registo_horas_service.planos.modelos;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Table(name = "PrecoPT" ,schema = "REGISTOS")
public class PrecoPT {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY) // Adiciona esta linha
    private Long id;
    private String nomePack;
    private String descricao;
    private double valor;
    private String tipo;

    public int getAulas() {
        var matches = java.util.regex.Pattern.compile("(\\d{1,5})\\s*(?:x\\b|aulas?\\b)",
                java.util.regex.Pattern.CASE_INSENSITIVE).matcher(nomePack + " " + descricao);
        return matches.find() ? Integer.parseInt(matches.group(1)) : 0;
    }
}
