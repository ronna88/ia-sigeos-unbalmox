package com.suxberger.jira.controller;

import com.suxberger.jira.clients.VtigerClient;
import com.suxberger.jira.services.VtigerServices;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

@Path("/vtiger")
public class VtigerController {

    private final VtigerServices vtigerServices;

    public VtigerController(VtigerServices vtigerServices) {
        this.vtigerServices = vtigerServices;
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Object iaBypass(@QueryParam("chave") String raChave) {
        return  vtigerServices.iniciarProcessoCotacao(raChave);
    }
}
