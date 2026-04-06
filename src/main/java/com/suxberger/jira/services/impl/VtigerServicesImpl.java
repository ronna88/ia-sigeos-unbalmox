package com.suxberger.jira.services.impl;

import com.suxberger.ai.utils.Utils;
import com.suxberger.jira.clients.VtigerClient;
import com.suxberger.jira.projection.GridDataProjection;
import com.suxberger.jira.projection.RequisicaoProjection;
import com.suxberger.jira.services.RaServices;
import com.suxberger.jira.services.VtigerServices;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@ApplicationScoped
public class VtigerServicesImpl implements VtigerServices {

    private final Set<String> emProcessamento = ConcurrentHashMap.newKeySet();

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
        if (!emProcessamento.add(raChave)) {
            Log.warn("Requisição duplicada ignorada no bypass - já em processamento: " + raChave);
            return "Requisição já está sendo processada: " + raChave;
        }
        try {
            RequisicaoProjection requisicaoProjection = raServices.buscarDadosRequisicao(raChave);
            GridDataProjection gridDataProjection = raServices.getGridData(raChave);
            return vtigerClient.criarCotacao(requisicaoProjection.summary(), raChave, requisicaoProjection.displayName(), gridDataProjection);
        } finally {
            emProcessamento.remove(raChave);
        }
    }

    @Override
    public String criarCotacao(String raSummary, String raChave, String displayName, GridDataProjection gridData) {
        return vtigerClient.criarCotacao(raSummary, raChave, displayName, gridData);
    }


}
