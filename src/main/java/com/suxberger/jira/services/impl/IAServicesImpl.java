package com.suxberger.jira.services.impl;

import com.suxberger.ai.ApprovalAgent;
import com.suxberger.ai.SIPACPackageExpert;
import com.suxberger.jira.services.IAServices;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class IAServicesImpl implements IAServices {
    private final ApprovalAgent approvalAgent;
    private final SIPACPackageExpert sipacPackageExpert;

    public IAServicesImpl(ApprovalAgent approvalAgent,  SIPACPackageExpert sipacPackageExpert) {
        this.approvalAgent = approvalAgent;
        this.sipacPackageExpert = sipacPackageExpert;
    }

    @Override
    public String solicitarAprovacaoIA(String descricao, Object gridData) {
        String approvalRequest =
                String.format("Solicitação de aprovação para a Requisição de materiais. " +
                        "Considere as descrições SIPAC e a Descrição da OS e a Desciçao Justificativa: %s" +
                        " para poder avaliar a solicitação. TODAS as descrições SÃO embasamento para aprovação ou não dos materiais. " +
                        "Materiais solicitados: %s", descricao, gridData);

        Log.debug("Approval Request: " + approvalRequest);
                return approvalAgent.ask(approvalRequest);
    }

    @Override
    public String aprovacaoSIPACeOS(String message) {
        Log.info("Mensagem para SIPACPackageExpert: " + message);
        return sipacPackageExpert.message(message);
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
