package com.suxberger.jira.projection;

/** Desfecho do reprocessamento manual de uma RA no Trakis (a rota /almox o traduz em status HTTP). */
public record ReprocessamentoResultado(Situacao situacao, String mensagem) {

    public enum Situacao { CRIADA, JA_EXISTIA, DESLIGADO, SEM_EMAIL, EM_PROCESSAMENTO, NAO_APROVADA }
}
