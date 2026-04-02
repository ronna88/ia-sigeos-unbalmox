package com.suxberger.jira.services.impl;

import com.suxberger.ai.utils.Utils;
import com.suxberger.jira.clients.VtigerClient;
import com.suxberger.jira.projection.GridDataProjection;
import com.suxberger.jira.projection.RequisicaoProjection;
import com.suxberger.jira.services.RaServices;
import com.suxberger.jira.services.VtigerServices;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class VtigerServicesImpl implements VtigerServices {

    private final VtigerClient vtigerClient;
    private final RaServices raServices;
    private final Utils utils;

    public VtigerServicesImpl(VtigerClient vtigerClient, RaServices raServices,  Utils utils) {
        this.vtigerClient = vtigerClient;
        this.raServices = raServices;
        this.utils = utils;
    }

    @Override
    public String iniciarProcessoCotacao(String raChave) {
        RequisicaoProjection requisicaoProjection = raServices.buscarDadosRequisicao(raChave);
        GridDataProjection gridDataProjection = raServices.getGridData(raChave);
        return vtigerClient.criarCotacao(requisicaoProjection.summary(), raChave, requisicaoProjection.displayName(), gridDataProjection);
    }






}
