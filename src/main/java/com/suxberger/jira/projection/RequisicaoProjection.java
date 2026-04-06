package com.suxberger.jira.projection;

public record RequisicaoProjection(
        String chave,
        String osChave,
        String sipac,
        String summary,
        String descricao,
        String displayName,
        String SIPACDescricao,
        String OSDescricao,
        String JustificativaDescricao
) {
}
