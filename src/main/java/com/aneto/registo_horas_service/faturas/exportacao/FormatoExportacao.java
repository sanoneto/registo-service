package com.aneto.registo_horas_service.faturas.exportacao;

public enum FormatoExportacao {
    XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    CSV("csv", "text/csv; charset=utf-8"), PDF("pdf", "application/pdf"), ZIP("zip", "application/zip");

    private final String extensao;
    private final String tipo;

    FormatoExportacao(String extensao, String tipo) { this.extensao = extensao; this.tipo = tipo; }
    public String extensao() { return extensao; }
    public String tipo() { return tipo; }
}
