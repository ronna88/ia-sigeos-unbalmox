package com.suxberger.jira.services.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.suxberger.jira.clients.GridClient;
import com.suxberger.jira.clients.JiraClient;
import com.suxberger.jira.clients.WhatsappClient;
import com.suxberger.jira.exception.JiraException;
import com.suxberger.jira.exception.VtigerException;
import com.suxberger.jira.projection.GridDataProjection;
import com.suxberger.jira.services.AlmoxAppServices;
import com.suxberger.jira.services.IAServices;
import com.suxberger.jira.services.VtigerServices;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RaServicesImplTest {

    private static final String CHAVE = "RA-15200";

    static final String RA_JSON = """
            {"key":"RA-15200","fields":{
              "summary":"Material para UNB-123",
              "creator":{"displayName":"Maria Criadora","emailAddress":"criadora@unb.br"},
              "reporter":{"displayName":"Joao Relator","emailAddress":"relator@unb.br"},
              "description":{"content":[
                {"type":"paragraph","content":[{"type":"text","text":"Número da OS: UNB-123"}]},
                {"type":"paragraph","content":[{"type":"text","text":"Número SIPAC: NAO"}]}
              ]}}}
            """;

    static final String GRID_JSON = """
            {"rows":[{"columns":{"desc":{"label":"Parafuso","productid":"10"},"qtde":"2","qtde_retirada":null}}]}
            """;

    static final String APPROVAL_PENDENTE = """
            {"values":[{"id":"77","finalDecision":"pending","canAnswerApproval":true}]}
            """;

    private JiraClient jiraClient;
    private GridClient gridClient;
    private IAServices iaServices;
    private VtigerServices vtigerServices;
    private WhatsappClient whatsappClient;
    private AlmoxAppServices almoxAppServices;
    private RaServicesImpl raServices;

    private RaServicesImpl criarServico(boolean vtigerHabilitado) {
        return new RaServicesImpl(jiraClient, new ObjectMapper(), gridClient, iaServices,
                vtigerServices, whatsappClient, almoxAppServices, vtigerHabilitado);
    }

    @BeforeEach
    void preparar() {
        jiraClient = mock(JiraClient.class);
        gridClient = mock(GridClient.class);
        iaServices = mock(IAServices.class);
        vtigerServices = mock(VtigerServices.class);
        whatsappClient = mock(WhatsappClient.class);
        almoxAppServices = mock(AlmoxAppServices.class);
        raServices = criarServico(true);

        when(jiraClient.getOs(CHAVE)).thenReturn(RA_JSON);
        when(gridClient.getGridData(CHAVE)).thenReturn(GRID_JSON);
        when(iaServices.aprovacaoSIPACeOS(anyString())).thenReturn("Aprovado");
        when(iaServices.solicitarAprovacaoIA(anyString(), any())).thenReturn("Aprovado: ok");
        when(iaServices.limpezaResposta(anyString())).thenReturn("Aprovado");
    }

    @Test
    void criaCotacaoNoVtigerQuandoIaAprovaEJiraTemAprovacaoPendente() {
        when(jiraClient.getApprovalStatus(CHAVE)).thenReturn(APPROVAL_PENDENTE);
        when(jiraClient.approveRequest(CHAVE, "77")).thenReturn("ok");
        when(vtigerServices.criarCotacao(anyString(), anyString(), anyString(), any())).thenReturn("QUO=1");

        Object resposta = raServices.entradaProcessamento(CHAVE);

        assertEquals("Solicitação aprovada e cotação criada no Vtiger: QUO=1", resposta);
        verify(jiraClient).approveRequest(CHAVE, "77");
        ArgumentCaptor<GridDataProjection> grid = ArgumentCaptor.forClass(GridDataProjection.class);
        verify(vtigerServices).criarCotacao(eq("UNB-123"), eq(CHAVE), eq("Maria Criadora"), grid.capture());
        verify(almoxAppServices).enviarEmParalelo(any(), eq(grid.getValue()));
        assertEquals("10", grid.getValue().rows().get(0).columns().desc().productid());
    }

    @Test
    void iaVtigerETrakisRecebemOGridComMateriaisRepetidosSomados() {
        String gridRepetido = """
                {"rows":[
                 {"columns":{"desc":{"label":"Bucha","productid":"44041"},"qtde":"5"}},
                 {"columns":{"desc":{"label":"Prego","productid":"7"},"qtde":"1"}},
                 {"columns":{"desc":{"label":"Bucha","productid":"44041"},"qtde":"2"}}]}
                """;
        when(gridClient.getGridData(CHAVE)).thenReturn(gridRepetido);
        when(jiraClient.getApprovalStatus(CHAVE)).thenReturn(APPROVAL_PENDENTE);
        when(vtigerServices.criarCotacao(anyString(), anyString(), anyString(), any())).thenReturn("QUO=1");

        raServices.entradaProcessamento(CHAVE);

        ArgumentCaptor<Object> ia = ArgumentCaptor.forClass(Object.class);
        ArgumentCaptor<GridDataProjection> vtiger = ArgumentCaptor.forClass(GridDataProjection.class);
        ArgumentCaptor<GridDataProjection> trakis = ArgumentCaptor.forClass(GridDataProjection.class);
        verify(iaServices).solicitarAprovacaoIA(anyString(), ia.capture());
        verify(vtigerServices).criarCotacao(anyString(), anyString(), anyString(), vtiger.capture());
        verify(almoxAppServices).enviarEmParalelo(any(), trakis.capture());
        GridDataProjection somado = (GridDataProjection) ia.getValue();
        assertEquals(2, somado.rows().size());
        assertEquals("7", somado.rows().get(0).columns().qtde());
        assertEquals(somado, vtiger.getValue());
        assertEquals(somado, trakis.getValue());
    }

    @Test
    void creatorNuloNaoQuebraENomeEEmailCaemNoReporter() {
        String semCreator = RA_JSON.replaceFirst("\"creator\":\\{[^}]*\\},", "");
        when(jiraClient.getOs(CHAVE)).thenReturn(semCreator);

        var dados = raServices.buscarDadosRequisicao(CHAVE);

        assertEquals("Joao Relator", dados.displayName());
        assertEquals("relator@unb.br", dados.requesterEmail());
    }

    @Test
    void estaAprovadaNoJiraLeSomenteOFinalDecision() {
        when(jiraClient.getApprovalStatus(CHAVE)).thenReturn(
                "{\"values\":[{\"id\":\"1\",\"finalDecision\":\"approved\",\"canAnswerApproval\":false}]}");
        assertTrue(raServices.estaAprovadaNoJira(CHAVE));

        when(jiraClient.getApprovalStatus(CHAVE)).thenReturn(APPROVAL_PENDENTE);
        assertFalse(raServices.estaAprovadaNoJira(CHAVE));

        when(jiraClient.getApprovalStatus(CHAVE)).thenReturn("{\"values\":[]}");
        assertFalse(raServices.estaAprovadaNoJira(CHAVE));

        verify(jiraClient, never()).approveRequest(anyString(), anyString());
        verify(whatsappClient, never()).sendMessage(anyString(), anyString());
    }

    @Test
    void validacaoDoSipacNoReprocessamentoPropagaOMotivoSemNotificar() {
        String sipacErrado = RA_JSON.replace("Número SIPAC: NAO", "Número SIPAC: 2026/999");
        when(jiraClient.getOs(CHAVE)).thenReturn(sipacErrado);

        var e = assertThrows(com.suxberger.jira.exception.ValidacaoRaException.class,
                () -> raServices.buscarDadosRequisicaoSemNotificar(CHAVE));

        assertTrue(e.getMessage().contains("SIPAC"));
        verify(whatsappClient, never()).sendMessage(anyString(), anyString());
    }

    @Test
    void trakisEDespachadoAntesDoVtiger() {
        when(jiraClient.getApprovalStatus(CHAVE)).thenReturn(APPROVAL_PENDENTE);
        when(vtigerServices.criarCotacao(anyString(), anyString(), anyString(), any())).thenReturn("QUO=1");

        raServices.entradaProcessamento(CHAVE);

        InOrder ordem = inOrder(jiraClient, almoxAppServices, vtigerServices);
        ordem.verify(jiraClient).approveRequest(CHAVE, "77");
        ordem.verify(almoxAppServices).enviarEmParalelo(any(), any());
        ordem.verify(vtigerServices).criarCotacao(anyString(), anyString(), anyString(), any());
    }

    @Test
    void falhaDoVtigerContinuaSubindoMasTrakisJaFoiChamado() {
        when(jiraClient.getApprovalStatus(CHAVE)).thenReturn(APPROVAL_PENDENTE);
        when(vtigerServices.criarCotacao(anyString(), anyString(), anyString(), any()))
                .thenThrow(new VtigerException("vtiger fora"));

        assertThrows(VtigerException.class, () -> raServices.entradaProcessamento(CHAVE));

        verify(almoxAppServices).enviarEmParalelo(any(), any());
    }

    @Test
    void leituraSemNotificarNaoAvisaRecusadaNoWhatsappEmCasoDeErro() {
        when(jiraClient.getOs(CHAVE)).thenThrow(new JiraException("jira fora"));
        when(gridClient.getGridData(CHAVE)).thenReturn("não é json");

        assertThrows(JiraException.class, () -> raServices.buscarDadosRequisicaoSemNotificar(CHAVE));
        assertThrows(JiraException.class, () -> raServices.getGridDataSemNotificar(CHAVE));

        verify(whatsappClient, never()).sendMessage(anyString(), anyString());
    }

    @Test
    void leituraComNotificacaoContinuaAvisandoNoWebhook() {
        when(jiraClient.getOs(CHAVE)).thenThrow(new JiraException("jira fora"));

        assertThrows(JiraException.class, () -> raServices.buscarDadosRequisicao(CHAVE));

        verify(whatsappClient).sendMessage(eq(CHAVE), anyString());
    }

    @Test
    void comVtigerDesligadoNaoChamaVtigerMasAprovaNoJiraEChamaTrakis() {
        when(jiraClient.getApprovalStatus(CHAVE)).thenReturn(APPROVAL_PENDENTE);
        when(jiraClient.approveRequest(CHAVE, "77")).thenReturn("ok");

        Object resposta = criarServico(false).entradaProcessamento(CHAVE);

        verify(vtigerServices, never()).criarCotacao(anyString(), anyString(), anyString(), any());
        verify(jiraClient).approveRequest(CHAVE, "77");
        verify(almoxAppServices).enviarEmParalelo(any(), any());
        assertTrue(resposta.toString().contains("Vtiger desligado"));
    }

    @Test
    void naoCriaCotacaoQuandoNaoHaAprovacaoPendenteNoJira() {
        when(jiraClient.getApprovalStatus(CHAVE)).thenReturn("{\"values\":[]}");

        Object resposta = raServices.entradaProcessamento(CHAVE);

        assertTrue(resposta.toString().contains("Aprovação não disponível"));
        verify(vtigerServices, never()).criarCotacao(anyString(), anyString(), anyString(), any());
        verify(almoxAppServices, never()).enviarEmParalelo(any(), any());
    }

    @Test
    void extraiEmailDoReporterComCreatorDeReserva() {
        assertEquals("relator@unb.br", raServices.buscarDadosRequisicao(CHAVE).requesterEmail());

        when(jiraClient.getOs(CHAVE)).thenReturn(RA_JSON.replace("relator@unb.br", ""));
        assertEquals("criadora@unb.br", raServices.buscarDadosRequisicao(CHAVE).requesterEmail());
    }

    @Test
    void notificaWhatsappENaoCriaCotacaoQuandoIaRejeita() {
        when(iaServices.limpezaResposta(anyString())).thenReturn("Rejeitado");
        when(iaServices.solicitarAprovacaoIA(anyString(), any())).thenReturn("Rejeitado: sem estoque");

        raServices.entradaProcessamento(CHAVE);

        verify(whatsappClient).sendMessage(CHAVE, "Rejeitado: sem estoque");
        verify(vtigerServices, never()).criarCotacao(anyString(), anyString(), anyString(), any());
        verify(jiraClient, never()).approveRequest(anyString(), anyString());
    }
}
