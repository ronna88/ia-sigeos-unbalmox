package com.suxberger.jira.services.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suxberger.ai.ApprovalAgent;
import com.suxberger.jira.clients.GridClient;
import com.suxberger.jira.clients.JiraClient;
import com.suxberger.jira.clients.VtigerClient;
import com.suxberger.jira.clients.WhatsappClient;
import com.suxberger.jira.exception.IntegracaoException;
import com.suxberger.jira.exception.JiraException;
import com.suxberger.jira.projection.ApprovalStatusProjection;
import com.suxberger.jira.projection.GridDataProjection;
import com.suxberger.jira.projection.RADataProjection;
import com.suxberger.jira.projection.RequisicaoProjection;
import com.suxberger.jira.services.RaServices;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;

import java.text.Normalizer;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@ApplicationScoped
public class RaServicesImpl implements RaServices {

    private final Set<String> emProcessamento = ConcurrentHashMap.newKeySet();

    private final JiraClient jiraClient;
    private final ObjectMapper objectMapper;
    private final ApprovalAgent approvalAgent;
    private final GridClient gridClient;
    private final VtigerClient vtigerClient;
    private final WhatsappClient whatsappClient;

    public RaServicesImpl(JiraClient jiraClient, ObjectMapper objectMapper,
                          ApprovalAgent approvalAgent, GridClient gridClient,
                          VtigerClient vtigerClient, WhatsappClient whatsappClient) {
        this.jiraClient = jiraClient;
        this.objectMapper = objectMapper;
        this.approvalAgent = approvalAgent;
        this.gridClient = gridClient;
        this.vtigerClient = vtigerClient;
        this.whatsappClient = whatsappClient;
    }

    @Override
    public Object entradaProcessamento(String raChave) {
        if (!emProcessamento.add(raChave)) {
            Log.warn("Requisição duplicada ignorada - já em processamento: " + raChave);
            return "Requisição já está sendo processada: " + raChave;
        }
        try {
            RequisicaoProjection dadosRequisicao = buscarDadosRequisicao(raChave);
            GridDataProjection gridData = getGridData(dadosRequisicao.chave());
            String iaResponse = solicitarAprovacaoIA(dadosRequisicao.descricao(), gridData);
            if (iaResponse == null || iaResponse.isEmpty()) {
                Log.error("IA não retornou uma resposta para a RA: " + dadosRequisicao.chave());
                return "Não foi possível receber retorno da IA";
            }
            return processarResultadoIA(iaResponse, dadosRequisicao, gridData);
        } finally {
            emProcessamento.remove(raChave);
        }
    }

    private Object processarResultadoIA(String iaResponse, RequisicaoProjection dadosRequisicao, GridDataProjection gridData) {
        switch (limparRespostaIA(iaResponse)) {
            case "Aprovado":
                return processarAprovacao(dadosRequisicao, gridData);
            case "Rejeitado":
                Log.info("Solicitação rejeitada pela IA. Notificar Gabriel pelo WhatsApp.");
                notificarRejeicao(dadosRequisicao.chave(), iaResponse);
                return iaResponse;
            default:
                Log.error("Resposta inesperada da IA: " + iaResponse);
                throw new IntegracaoException("Resposta inesperada da IA: " + iaResponse);
        }
    }

    private Object processarAprovacao(RequisicaoProjection dadosRequisicao, GridDataProjection gridData) {
        Log.info("Solicitação aprovada pela IA. Enviando aprovação para o Jira...");
        String approvalId = obterAprovacaoPendente(dadosRequisicao.chave());
        Log.info("Approval ID obtido do Jira: " + approvalId);
        if (approvalId == null) {
            Log.info("Aprovação já realizada ou não disponível para: " + dadosRequisicao.chave());
            return "Aprovação não disponível no Jira para: " + dadosRequisicao.chave();
        }
        String approveResponse = jiraClient.approveRequest(dadosRequisicao.chave(), approvalId);
        Log.info(approveResponse);

        String vtigerResponse = criarCotacaoVtiger(dadosRequisicao.summary(), dadosRequisicao.chave(), dadosRequisicao.creatorEmail(), gridData);
        Log.info(vtigerResponse);
        return "Solicitação aprovada e cotação criada no Vtiger: " + vtigerResponse;
    }

    private String obterAprovacaoPendente(String raChave) {
        try {
            String approvalStatusResponse = jiraClient.getApprovalStatus(raChave);
            ApprovalStatusProjection approvalStatus = objectMapper.readValue(approvalStatusResponse, ApprovalStatusProjection.class);
            Log.debug("Status de aprovação no Jira: " + approvalStatus);
            if (approvalStatus != null && !approvalStatus.values().isEmpty()
                    && approvalStatus.values().get(0).finalDecision().equals("pending")
                    && approvalStatus.values().get(0).canAnswerApproval()) {
                return approvalStatus.values().get(0).id();
            }
            Log.info("Não há aprovações pendentes para a RA: " + raChave);
            return null;
        } catch (JsonProcessingException e) {
            throw new JiraException("Falha ao mapear resposta de status de aprovação do Jira", e);
        }
    }

    private String solicitarAprovacaoIA(String raDescricao, GridDataProjection gridData) {
        String approvalRequest =
                String.format("Solicitação de aprovação para a Requisição de materiais. " +
                        "Considere as descrições SIPAC e a Descrição da OS: %s" +
                        " para poder avaliar a solicitação. Ambas as descrições são embasamento para aprovação ou não dos materiais. " +
                        "Materiais solicitados: %s", raDescricao, gridData);

        Log.debug("Approval Request: " + approvalRequest);
        return approvalAgent.ask(approvalRequest);
    }

    private String criarCotacaoVtiger(String raSummary, String raChave, String creatorEmail, GridDataProjection gridData) {
        String vtigerResponse = vtigerClient.criarCotacao(raSummary, raChave, creatorEmail, gridData);
        Log.info("Vtiger cotação criada: " + vtigerResponse);
        return vtigerResponse;
    }

    private void notificarRejeicao(String chave, String mensagem) {
        Log.info("Notificando rejeição para Gabriel via WhatsApp. Chave: " + chave + " | Mensagem: " + mensagem);
        whatsappClient.sendMessage(chave, mensagem);
    }

    private String limparRespostaIA(String iaResponse) {
        Log.info(iaResponse);
        String limpa = iaResponse.replaceFirst("^\\*{1,3}", "").trim();
        if (limpa.startsWith("Aprovado:") || limpa.startsWith("Aprovado*")) {
            return "Aprovado";
        } else if (limpa.startsWith("Rejeitado:") || limpa.startsWith("Rejeitado*")) {
            return "Rejeitado";
        }
        return iaResponse;
    }

    private GridDataProjection getGridData(String raChave) {
        String responseGrid = gridClient.getGridData(raChave);
        Log.debug("Grid raw response: " + responseGrid);
        try {
            GridDataProjection gridData = objectMapper.readValue(responseGrid, GridDataProjection.class);
            Log.info("Grid parsed - rows: " + gridData.rows().size());
            return gridData;
        } catch (JsonProcessingException e) {
            notificarRejeicao(raChave, "Erro ao processar dados do Grid para a RA: " + raChave);
            throw new JiraException("Falha ao mapear resposta do Grid", e);
        }
    }

    private RequisicaoProjection buscarDadosRequisicao(String raChave) {
        try {
            String body = jiraClient.getOs(raChave);
            RADataProjection ra = objectMapper.readValue(body, RADataProjection.class);
            String descricao = ra.fields().description().extractPlainText();
            String osChave = ra.fields().description().extractOsChave();
            String sipac = ra.fields().description().extractSipac();
            String tituloQUO = criaResumoVtigerQUO(sipac, osChave);
            String creatorEmail = ra.fields().creator().emailAddress();
            Log.info("Requisição: chave=" + raChave + " osChave=" + osChave + " sipac=" + sipac + "Título QUO=" + tituloQUO + " Descricao=" + descricao);
            return new RequisicaoProjection(raChave, osChave, sipac, tituloQUO, descricao, creatorEmail);
        } catch (IntegracaoException e) {
            Log.error("Erro de integração ao buscar dados da RA: " + raChave, e);
            notificarRejeicao(raChave, "Erro de integração ao buscar dados da RA: " + raChave);
            throw new JiraException("Erro de integração ao buscar dados da RA: " + raChave, e);
        }
        catch (JsonProcessingException e) {
            Log.error("Erro ao mapear resposta do Jira para RADataProjection. " , e);
            throw new JiraException("Falha ao mapear resposta do Jira", e);
        }
    }

   private String arrumarString(String texto) {
        String emBranco = "";

        if (texto == null || texto.equals("")) {
            return emBranco;
        }

        if (texto.contains("\"")) {
            texto = texto.replace("\"", "");
        }

       texto = texto.toUpperCase();

        if (texto.equals("nao") || texto.equals("não") ) {
            return emBranco;
        }

        return texto;
   }

    private String criaResumoVtigerQUO(String sipac, String osChave) {
        String trimmedSipac = sipac.trim();
        String trimmedOsChave = osChave.trim();
        
        String resolvedSipac = arrumarString(trimmedSipac);
        String resolvedOsChave = arrumarString(trimmedOsChave);


        if (resolvedSipac.isBlank()) {
            return resolvedOsChave;
        }

        return resolvedSipac + "/" + resolvedOsChave;
    }
}
