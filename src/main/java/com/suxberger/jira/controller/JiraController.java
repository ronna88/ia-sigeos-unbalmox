package com.suxberger.jira.controller;

import com.suxberger.jira.clients.JiraClient;
import com.suxberger.jira.services.RaServices;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;

@Path("/jira")
public class JiraController {

    private final JiraClient jiraClient;
    private final RaServices raServices;

    public JiraController(JiraClient jiraClient, RaServices raServices) {
        this.jiraClient = jiraClient;
        this.raServices = raServices;
    }

    @GET
    @Path("/requisicao-material")
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    public Object getDadosRequisicaoMaterial(@QueryParam("chave") String chave) {

        return raServices.entradaProcessamento(chave);
    }

    @GET
    @Path("/os-description")
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    public String getOSDescription(@QueryParam("chave") String chave) {
        return jiraClient.getOs(chave);
    }

}
