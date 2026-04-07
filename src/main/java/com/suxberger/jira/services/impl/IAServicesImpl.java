package com.suxberger.jira.services.impl;

import com.suxberger.ai.ApprovalAgent;
import com.suxberger.jira.services.IAServices;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class IAServicesImpl implements IAServices {
    private final ApprovalAgent approvalAgent;

    public IAServicesImpl(ApprovalAgent approvalAgent) {
        this.approvalAgent = approvalAgent;
    }

    @Override
    public String solicitarAprovacaoIA(String dadosRequisicao, Object gridData) {
        String approvalRequest =
                String.format("Solicitação de aprovação para a Requisição de materiais. " +
                        "Considere as descrições SIPAC e a Descrição da OS juntamente com a Descrição Justificativa (SERVIÇO QUE VAI SER REALIZADO)" +
                        " para poder avaliar a solicitação. AS 3 descrições são embasamento para aprovação ou não dos materiais. " +
                        "SEGUE: %s\nMateriais solicitados: %s", dadosRequisicao, gridData);

        Log.debug("Approval Request: " + approvalRequest);
                return approvalAgent.ask(approvalRequest);
    }

    @Override
    public String limpezaResposta(String iaResponse) {
        Log.info(iaResponse);
        String limpa = iaResponse.replaceFirst("^\\*{1,3}", "").trim();
        if (limpa.startsWith("Aprovado:") || limpa.startsWith("Aprovado*")) {
            return "Aprovado";
        } else if (limpa.startsWith("Rejeitado:") || limpa.startsWith("Rejeitado*")) {
            return "Rejeitado";
        }
        return limpa;
    }


}
