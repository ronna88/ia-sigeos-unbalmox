package com.suxberger.ai;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class ApprovalAgent {

    @Inject
    PackageExpert expert;

    @Inject
    SIPACPackageExpert sipac;

    public String ask(String message) {
        return expert.message(message);
    }

    public String sipacAsk(String resumo, String descricao) {
        return sipac.message(resumo, descricao);
    }
}
