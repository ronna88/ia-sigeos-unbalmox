package com.suxberger.jira.services;

import com.suxberger.jira.projection.GridDataProjection;
import com.suxberger.jira.projection.RADataProjection;
import com.suxberger.jira.projection.RequisicaoProjection;

public interface RaServices {

    Object entradaProcessamento (String chave);

    RequisicaoProjection buscarDadosRequisicao(String raChave);

    GridDataProjection getGridData(String raChave);

    /** Mesma leitura de {@link #buscarDadosRequisicao}, mas sem avisar "recusada" no WhatsApp em caso de erro. */
    RequisicaoProjection buscarDadosRequisicaoSemNotificar(String raChave);

    /** Mesma leitura de {@link #getGridData}, mas sem avisar "recusada" no WhatsApp em caso de erro. */
    GridDataProjection getGridDataSemNotificar(String raChave);

    /** Somente leitura: a aprovação da RA no Jira já foi dada (finalDecision = approved)? */
    boolean estaAprovadaNoJira(String raChave);
}
