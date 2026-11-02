package com.suxberger.jira.exception;

import io.quarkus.logging.Log;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

import java.time.Instant;
import java.util.Map;

@Provider
public class GlobalExceptionHandler implements ExceptionMapper<IntegracaoException> {

    @Override
    public Response toResponse(IntegracaoException exception) {
        Log.error("Erro de integração: " + exception.getMessage(), exception);

        int status = resolverStatus(exception);

        Map<String, Object> body = Map.of(
                "codigo", status,
                "mensagem", exception.getMessage(),
                "timestamp", Instant.now().toString()
        );

        return Response.status(status).entity(body).build();
    }

    private int resolverStatus(IntegracaoException exception) {
        if (exception instanceof JiraException) {
            return Response.Status.BAD_GATEWAY.getStatusCode();
        } else if (exception instanceof VtigerException) {
            return Response.Status.BAD_GATEWAY.getStatusCode();
        } else if (exception instanceof AlmoxException) {
            return Response.Status.BAD_GATEWAY.getStatusCode();
        } else if (exception instanceof WhatsappException) {
            return Response.Status.BAD_GATEWAY.getStatusCode();
        }
        return Response.Status.INTERNAL_SERVER_ERROR.getStatusCode();
    }
}
