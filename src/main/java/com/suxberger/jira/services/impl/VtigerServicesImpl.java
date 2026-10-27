package com.suxberger.jira.services.impl;

import com.suxberger.ai.utils.Utils;
import com.suxberger.jira.clients.VtigerClient;
import com.suxberger.jira.projection.GridDataProjection;
import com.suxberger.jira.projection.RequisicaoProjection;
import com.suxberger.jira.services.RaServices;
import com.suxberger.jira.services.VtigerServices;
import com.suxberger.jira.util.GridUtil;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@ApplicationScoped
public class VtigerServicesImpl implements VtigerServices {

    private final Set<String> emProcessamento = ConcurrentHashMap.newKeySet();

    private final VtigerClient vtigerClient;
    private final RaServices raServices;
    private final Utils utils;
    private final boolean habilitado;

    public VtigerServicesImpl(VtigerClient vtigerClient, RaServices raServices, Utils utils,
                              @ConfigProperty(name = "vtiger.enabled", defaultValue = "true") boolean habilitado) {
        this.vtigerClient = vtigerClient;
        this.raServices = raServices;
        this.utils = utils;
        this.habilitado = habilitado;
    }

    @Override
    public String iniciarProcessoCotacao(String raChave) {
        if (!habilitado) {
            return mensagemDesligado(raChave);
        }
        if (!emProcessamento.add(raChave)) {
            Log.warn("Requisição duplicada ignorada no bypass - já em processamento: " + raChave);
            return "Requisição já está sendo processada: " + raChave;
        }
        try {
            RequisicaoProjection requisicaoProjection = raServices.buscarDadosRequisicao(raChave);
            // Mesmo material em mais de uma linha do grid vale a soma, igual ao webhook.
            GridDataProjection gridDataProjection = GridUtil.somarRepetidos(raServices.getGridData(raChave), raChave);
            return vtigerClient.criarCotacao(requisicaoProjection.summary(), raChave, requisicaoProjection.displayName(), gridDataProjection);
        } finally {
            emProcessamento.remove(raChave);
        }
    }

    @Override
    public String criarCotacao(String raSummary, String raChave, String displayName, GridDataProjection gridData) {
        if (!habilitado) {
            return mensagemDesligado(raChave);
        }
        return vtigerClient.criarCotacao(raSummary, raChave, displayName, gridData);
    }

    // Ponto único: nenhum caminho (webhook ou bypass /vtiger) cria cotação com vtiger.enabled=false.
    private String mensagemDesligado(String raChave) {
        String mensagem = "Vtiger desligado (VTIGER_ENABLED=false), cotação não criada para " + raChave;
        Log.info(mensagem);
        return mensagem;
    }
}
