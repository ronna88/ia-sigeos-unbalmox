package com.suxberger.jira.controller;

import com.suxberger.jira.exception.AlmoxException;
import com.suxberger.jira.exception.IntegracaoException;
import com.suxberger.jira.exception.ValidacaoRaException;
import com.suxberger.jira.projection.ReprocessamentoResultado;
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
            ReprocessamentoResultado r = almoxAppServices.reprocessarRequisicao(raChave);
            return resposta(statusDe(r.situacao()), r.mensagem());
        } catch (AlmoxException e) {
            Log.error("Trakis recusou o reprocessamento da RA " + raChave + " [" + e.getTipo() + "]", e);
            return respostaDoErroDoTrakis(e.getTipo());
        } catch (ValidacaoRaException e) {
            Log.warn("RA " + raChave + " não passou na validação: " + e.getMessage());
            return resposta(422, e.getMessage());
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

    // Mensagens fixas por tipo: nunca repassam corpo do Trakis nem e-mail.
    private Response respostaDoErroDoTrakis(AlmoxException.Tipo tipo) {
        return switch (tipo) {
            case SOLICITANTE_NAO_ENCONTRADO -> resposta(422, "Solicitante sem cadastro no Trakis");
            case PRODUTO_NAO_ENCONTRADO -> resposta(422, "Produto do grid não encontrado no Trakis");
            case PAYLOAD_INVALIDO -> resposta(422, "Dados da RA recusados pelo Trakis (payload inválido)");
            case ESTOQUE_INSUFICIENTE -> resposta(409, "Estoque insuficiente no Trakis");
            case INDISPONIVEL -> resposta(502, "Trakis indisponível, tente de novo");
            default -> resposta(502, "Falha ao reprocessar a RA. Consulte os logs.");
        };
    }

    private int statusDe(ReprocessamentoResultado.Situacao situacao) {
        return switch (situacao) {
            case CRIADA -> Response.Status.CREATED.getStatusCode();
            case JA_EXISTIA -> Response.Status.OK.getStatusCode();
            case DESLIGADO -> Response.Status.SERVICE_UNAVAILABLE.getStatusCode();
            case SEM_EMAIL -> 422;
            case EM_PROCESSAMENTO, NAO_APROVADA -> Response.Status.CONFLICT.getStatusCode();
        };
    }

    private Response resposta(Response.Status status, String mensagem) {
        return resposta(status.getStatusCode(), mensagem);
    }

    private Response resposta(int status, String mensagem) {
        return Response.status(status).entity(Map.of("mensagem", mensagem)).build();
    }
}
