package com.suxberger.jira.services;

import com.suxberger.jira.projection.GridDataProjection;
import com.suxberger.jira.projection.RADataProjection;
import com.suxberger.jira.projection.RequisicaoProjection;

public interface RaServices {

    Object entradaProcessamento (String chave);

    RequisicaoProjection buscarDadosRequisicao(String raChave);

    GridDataProjection getGridData(String raChave);
}
