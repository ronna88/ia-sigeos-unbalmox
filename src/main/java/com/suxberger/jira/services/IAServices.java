package com.suxberger.jira.services;

public interface IAServices {

        String solicitarAprovacaoIA(String descricao, Object gridData);

        Object limpezaResposta(String iaResponse);

        String aprovacaoSIPACeOS(String resumo, String Descricao);
}
