package com.suxberger.jira.services;

import com.suxberger.jira.projection.GridDataProjection;
import com.suxberger.jira.projection.ReprocessamentoResultado;
import com.suxberger.jira.projection.RequisicaoProjection;

public interface AlmoxAppServices {

    /**
     * Cria a requisição no Trakis em paralelo ao Vtiger. Nunca propaga exceção: falhas viram log + WhatsApp.
     * Com a integração desligada (almox.enabled=false) não faz nada.
     */
    void enviarEmParalelo(RequisicaoProjection requisicao, GridDataProjection gridData);

    /** Reprocessamento manual (rota /almox): busca a RA e o grid de novo e envia ao Trakis. Erros propagam. */
    ReprocessamentoResultado reprocessarRequisicao(String raChave);
}
