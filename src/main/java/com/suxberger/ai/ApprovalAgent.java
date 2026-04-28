package com.suxberger.ai;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class ApprovalAgent {

    @Inject
    PackageExpert expert;


    public String ask(String message) {
        return expert.message(message);
    }

}
