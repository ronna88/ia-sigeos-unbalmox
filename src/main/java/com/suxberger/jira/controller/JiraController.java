package com.suxberger.jira.controller;

import com.suxberger.jira.clients.JiraClient;
import com.suxberger.jira.clients.VtigerClient;
import com.suxberger.jira.services.RaServices;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;

@Path("/jira")
public class JiraController {

    private final JiraClient jiraClient;
    private final RaServices raServices;
    private final VtigerClient vtigerClient;


    public JiraController(JiraClient jiraClient, RaServices raServices, VtigerClient vtigerClient) {
        this.jiraClient = jiraClient;
        this.raServices = raServices;
        this.vtigerClient = vtigerClient;
    }


    @GET
    @Path("/requisicao-material")
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    public Object getDadosRequisicaoMaterial(@QueryParam("chave") String chave) {
        return raServices.getRADataProjection(chave);
    }

    @GET
    @Path("/os-description")
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    public String getOSDescription(@QueryParam("chave") String chave) {
        return jiraClient.getOs(chave);
    }

    @GET
    @Path("/vtiger/retrieve")
    @Produces(MediaType.APPLICATION_JSON)
    public String vtigerRetrieve(@QueryParam("id") String id) {
        return vtigerClient.retrieve(id);
    }

    @GET
    @Path("/vtiger/listtypes")
    @Produces(MediaType.APPLICATION_JSON)
    public String vtigerListTypes() {
        return vtigerClient.listTypes();
    }

    @GET
    @Path("/vtiger/describe")
    @Produces(MediaType.APPLICATION_JSON)
    public String vtigerDescribe(@QueryParam("module") String module) {
        return vtigerClient.describe(module);
    }

    @GET
    @Path("/vtiger/query")
    @Produces(MediaType.APPLICATION_JSON)
    public String vtigerQuery(@QueryParam("q") String query) {
        return vtigerClient.query(query);
    }

}
