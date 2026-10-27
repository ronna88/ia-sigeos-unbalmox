package com.suxberger.jira.projection;

/**
 * Resultado de uma chamada bem-sucedida ao Trakis (201 criada ou 200 já existente).
 *
 * @param itensConferem null quando o Trakis não informou (ex.: requisição recém-criada)
 */
public record AlmoxResultado(String id, String status, boolean duplicada, Boolean itensConferem) {

    public boolean itensDivergentes() {
        return duplicada && Boolean.FALSE.equals(itensConferem);
    }
}
