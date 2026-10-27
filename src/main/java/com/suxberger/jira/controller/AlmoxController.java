package com.suxberger.jira.controller;

import com.suxberger.jira.services.AlmoxAppServices;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

@Path("/almox")
public class AlmoxController {

    private final AlmoxAppServices almoxAppServices;

    public AlmoxController(AlmoxAppServices almoxAppServices) {
        this.almoxAppServices = almoxAppServices;
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Object reprocessar(@QueryParam("chave") String raChave) {
        return almoxAppServices.reprocessarRequisicao(raChave);
    }
}
