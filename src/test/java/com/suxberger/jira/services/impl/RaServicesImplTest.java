package com.suxberger.jira.services.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.suxberger.ai.ApprovalAgent;
import com.suxberger.jira.clients.GridClient;
import com.suxberger.jira.clients.JiraClient;
import com.suxberger.jira.clients.VtigerClient;
import com.suxberger.jira.clients.WhatsappClient;
import com.suxberger.jira.exception.IntegracaoException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RaServicesImplTest {

    private JiraClient jiraClient;
    private ObjectMapper objectMapper;
    private ApprovalAgent approvalAgent;
    private GridClient gridClient;
    private VtigerClient vtigerClient;
    private WhatsappClient whatsappClient;
    private RaServicesImpl raServices;

    // JSON fixtures
    private static final String JIRA_ISSUE_JSON = """
            {
              "key": "RA-100",
              "fields": {
                "summary": "Compra de papel A4",
                "description": {
                  "content": [
                    {
                      "type": "paragraph",
                      "content": [
                        { "type": "text", "text": "Solicitação de material" }
                      ]
                    },
                    {
                      "type": "paragraph",
                      "content": [
                        { "type": "text", "text": "Número SIPAC: 12345" }
                      ]
                    },
                    {
                      "type": "paragraph",
                      "content": [
                        { "type": "text", "text": "Número da OS: UNB-500" }
                      ]
                    }
                  ]
                }
              }
            }
            """;

    private static final String GRID_JSON = """
            {
              "rows": [
                {
                  "columns": {
                    "desc": { "label": "Papel A4", "productid": "101" },
                    "qtde": "50",
                    "unit": "resma",
                    "id_vtiger": "201"
                  }
                }
              ]
            }
            """;

    private static final String APPROVAL_PENDING_JSON = """
            {
              "values": [
                {
                  "id": "approval-1",
                  "finalDecision": "pending",
                  "canAnswerApproval": true
                }
              ]
            }
            """;

    private static final String APPROVAL_ALREADY_APPROVED_JSON = """
            {
              "values": [
                {
                  "id": "approval-2",
                  "finalDecision": "approved",
                  "canAnswerApproval": false
                }
              ]
            }
            """;

    @BeforeEach
    void setUp() {
        jiraClient = Mockito.mock(JiraClient.class);
        objectMapper = new ObjectMapper();
        approvalAgent = Mockito.mock(ApprovalAgent.class);
        gridClient = Mockito.mock(GridClient.class);
        vtigerClient = Mockito.mock(VtigerClient.class);
        whatsappClient = Mockito.mock(WhatsappClient.class);

        raServices = new RaServicesImpl(jiraClient, objectMapper, approvalAgent, gridClient, vtigerClient, whatsappClient);
    }

    // --- Fluxo de aprovação ---

    @Test
    void aprovacao_iaAprova_jiraPendente_criaVtiger() {
        when(jiraClient.getOs("RA-100")).thenReturn(JIRA_ISSUE_JSON);
        when(gridClient.getGridData("RA-100")).thenReturn(GRID_JSON);
        when(approvalAgent.ask(anyString())).thenReturn("Aprovado: material adequado");
        when(jiraClient.getApprovalStatus("UNB-500")).thenReturn(APPROVAL_PENDING_JSON);
        when(jiraClient.approveRequest(eq("RA-100"), eq("approval-1"))).thenReturn("OK");
        when(vtigerClient.criarCotacao(anyString(), eq("RA-100"), any())).thenReturn("Cotação criada com sucesso.");

        Object result = raServices.entradaProcessamento("RA-100");

        assertNotNull(result);
        assertTrue(result.toString().contains("Cotação criada"));
        verify(jiraClient).approveRequest("RA-100", "approval-1");
        verify(vtigerClient).criarCotacao(eq("Compra de papel A4"), eq("RA-100"), any());
        verify(whatsappClient, never()).sendMessage(anyString(), anyString());
    }

    @Test
    void aprovacao_iaAprova_jiraJaAprovado_naoChamaVtiger() {
        when(jiraClient.getOs("RA-100")).thenReturn(JIRA_ISSUE_JSON);
        when(gridClient.getGridData("RA-100")).thenReturn(GRID_JSON);
        when(approvalAgent.ask(anyString())).thenReturn("Aprovado: ok");
        when(jiraClient.getApprovalStatus("UNB-500")).thenReturn(APPROVAL_ALREADY_APPROVED_JSON);

        Object result = raServices.entradaProcessamento("RA-100");

        assertNotNull(result);
        assertTrue(result.toString().contains("Aprovação não disponível"));
        verify(jiraClient, never()).approveRequest(anyString(), anyString());
        verify(vtigerClient, never()).criarCotacao(anyString(), anyString(), any());
    }

    // --- Fluxo de rejeição ---

    @Test
    void rejeicao_iaRejeita_notificaWhatsApp() {
        when(jiraClient.getOs("RA-100")).thenReturn(JIRA_ISSUE_JSON);
        when(gridClient.getGridData("RA-100")).thenReturn(GRID_JSON);
        when(approvalAgent.ask(anyString())).thenReturn("Rejeitado: material incompatível");

        Object result = raServices.entradaProcessamento("RA-100");

        assertEquals("Rejeitado: material incompatível", result);
        verify(whatsappClient).sendMessage(eq("RA-100"), eq("Rejeitado: material incompatível"));
        verify(jiraClient, never()).approveRequest(anyString(), anyString());
        verify(vtigerClient, never()).criarCotacao(anyString(), anyString(), any());
    }

    // --- Resposta inesperada da IA ---

    @Test
    void respostaInesperada_lancaExcecao() {
        when(jiraClient.getOs("RA-100")).thenReturn(JIRA_ISSUE_JSON);
        when(gridClient.getGridData("RA-100")).thenReturn(GRID_JSON);
        when(approvalAgent.ask(anyString())).thenReturn("Talvez sim, talvez não");

        IntegracaoException ex = assertThrows(IntegracaoException.class,
                () -> raServices.entradaProcessamento("RA-100"));

        assertTrue(ex.getMessage().contains("Resposta inesperada da IA"));
        verify(whatsappClient, never()).sendMessage(anyString(), anyString());
        verify(vtigerClient, never()).criarCotacao(anyString(), anyString(), any());
    }

    // --- Aprovação com values vazio ---

    @Test
    void aprovacao_valuesVazio_naoChamaVtiger() {
        String approvalEmptyJson = """
                { "values": [] }
                """;

        when(jiraClient.getOs("RA-100")).thenReturn(JIRA_ISSUE_JSON);
        when(gridClient.getGridData("RA-100")).thenReturn(GRID_JSON);
        when(approvalAgent.ask(anyString())).thenReturn("Aprovado: tudo certo");
        when(jiraClient.getApprovalStatus("UNB-500")).thenReturn(approvalEmptyJson);

        Object result = raServices.entradaProcessamento("RA-100");

        assertTrue(result.toString().contains("Aprovação não disponível"));
        verify(jiraClient, never()).approveRequest(anyString(), anyString());
        verify(vtigerClient, never()).criarCotacao(anyString(), anyString(), any());
    }
}
