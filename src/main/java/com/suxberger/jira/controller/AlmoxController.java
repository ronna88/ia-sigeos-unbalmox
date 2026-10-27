package com.suxberger.jira.controller;

import com.suxberger.jira.exception.IntegracaoException;
import com.suxberger.jira.services.AlmoxAppServices;
import io.quarkus.logging.Log;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

@Path("/almox")
public class AlmoxController {

    static final String HEADER_CHAVE = "X-Reprocess-Key";
    private static final Pattern CHAVE_RA = Pattern.compile("^[A-Z][A-Z0-9]*-\\d+$");

    private final AlmoxAppServices almoxAppServices;
    private final Optional<String> reprocessKey;

    public AlmoxController(AlmoxAppServices almoxAppServices,
                           @ConfigProperty(name = "almox.reprocess-key") Optional<String> reprocessKey) {
        this.almoxAppServices = almoxAppServices;
        this.reprocessKey = reprocessKey.filter(k -> !k.isBlank());
    }

    @POST
    @Produces(MediaType.APPLICATION_JSON)
    public Response reprocessar(@QueryParam("chave") String raChave,
                                @HeaderParam(HEADER_CHAVE) String chaveInformada) {
        if (!autorizado(chaveInformada)) {
            return resposta(Response.Status.FORBIDDEN, "Acesso negado");
        }
        if (raChave == null || !CHAVE_RA.matcher(raChave).matches()) {
            return resposta(Response.Status.BAD_REQUEST, "Chave da RA inválida");
        }
        try {
            return Response.ok(Map.of("mensagem", almoxAppServices.reprocessarRequisicao(raChave))).build();
        } catch (IntegracaoException e) {
            Log.error("Falha ao reprocessar a RA " + raChave + " no Trakis", e);
            return resposta(Response.Status.BAD_GATEWAY, "Falha ao reprocessar a RA. Consulte os logs.");
        } catch (RuntimeException e) {
            Log.error("Erro inesperado ao reprocessar a RA " + raChave + " no Trakis", e);
            return resposta(Response.Status.INTERNAL_SERVER_ERROR, "Erro ao reprocessar a RA. Consulte os logs.");
        }
    }

    // Comparação em tempo constante; sem chave configurada a rota fica desligada.
    private boolean autorizado(String chaveInformada) {
        if (reprocessKey.isEmpty() || chaveInformada == null) {
            return false;
        }
        return MessageDigest.isEqual(reprocessKey.get().getBytes(StandardCharsets.UTF_8),
                chaveInformada.getBytes(StandardCharsets.UTF_8));
    }

    private Response resposta(Response.Status status, String mensagem) {
        return Response.status(status).entity(Map.of("mensagem", mensagem)).build();
    }
}
