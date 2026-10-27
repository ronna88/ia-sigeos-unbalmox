package com.suxberger.jira.controller;

import com.suxberger.jira.exception.AlmoxException;
import com.suxberger.jira.exception.AlmoxException.Tipo;
import com.suxberger.jira.projection.ReprocessamentoResultado;
import com.suxberger.jira.projection.ReprocessamentoResultado.Situacao;
import com.suxberger.jira.services.AlmoxAppServices;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AlmoxControllerTest {

    private final AlmoxAppServices servico = mock(AlmoxAppServices.class);

    private AlmoxController controller(String chave) {
        return new AlmoxController(servico, Optional.ofNullable(chave));
    }

    @Test
    void semHeaderRetorna403() {
        assertEquals(403, controller("segredo").reprocessar("RA-1", null).getStatus());
        verifyNoInteractions(servico);
    }

    @Test
    void headerErradoRetorna403() {
        assertEquals(403, controller("segredo").reprocessar("RA-1", "errado").getStatus());
        verifyNoInteractions(servico);
    }

    @Test
    void configVaziaRetorna403SempreInclusiveComHeaderVazio() {
        for (String config : new String[]{null, "", "  "}) {
            assertEquals(403, controller(config).reprocessar("RA-1", config == null ? "" : config).getStatus());
        }
        verifyNoInteractions(servico);
    }

    @Test
    void chaveInvalidaRetorna400() {
        for (String chave : new String[]{null, "", "ra-1", "RA-", "RA-1;DROP", "../RA-1", "RA-1 "}) {
            assertEquals(400, controller("segredo").reprocessar(chave, "segredo").getStatus(), String.valueOf(chave));
        }
        verifyNoInteractions(servico);
    }

    @Test
    void chaveValidaComHeaderCertoReprocessa() {
        when(servico.reprocessarRequisicao("RA-15200")).thenReturn(resultado(Situacao.CRIADA));

        Response r = controller("segredo").reprocessar("RA-15200", "segredo");

        assertEquals(201, r.getStatus());
        verify(servico).reprocessarRequisicao("RA-15200");
    }

    private static ReprocessamentoResultado resultado(Situacao situacao) {
        return new ReprocessamentoResultado(situacao, "msg");
    }

    @Test
    void situacoesViramStatusHttpCorretos() {
        var esperado = java.util.Map.of(Situacao.CRIADA, 201, Situacao.JA_EXISTIA, 200,
                Situacao.DESLIGADO, 503, Situacao.SEM_EMAIL, 422, Situacao.EM_PROCESSAMENTO, 409);
        esperado.forEach((situacao, status) -> {
            when(servico.reprocessarRequisicao("RA-1")).thenReturn(resultado(situacao));
            assertEquals(status, controller("segredo").reprocessar("RA-1", "segredo").getStatus(), situacao.name());
        });
    }

    @Test
    void erroRetornaMensagemGenericaSemDetalhe() {
        when(servico.reprocessarRequisicao("RA-1"))
                .thenThrow(new AlmoxException(Tipo.INDISPONIVEL, "detalhe interno secreto"));

        Response r = controller("segredo").reprocessar("RA-1", "segredo");

        assertEquals(502, r.getStatus());
        assertFalse(r.getEntity().toString().contains("secreto"));
    }
}
