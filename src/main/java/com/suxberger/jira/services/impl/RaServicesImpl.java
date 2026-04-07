package com.suxberger.jira.services.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suxberger.jira.clients.GridClient;
import com.suxberger.jira.clients.JiraClient;
import com.suxberger.jira.clients.WhatsappClient;
import com.suxberger.jira.exception.IntegracaoException;
import com.suxberger.jira.exception.JiraException;
import com.suxberger.jira.projection.ApprovalStatusProjection;
import com.suxberger.jira.projection.GridDataProjection;
import com.suxberger.jira.projection.RADataProjection;
import com.suxberger.jira.projection.RequisicaoProjection;
import com.suxberger.jira.services.IAServices;
import com.suxberger.jira.services.RaServices;
import com.suxberger.jira.services.VtigerServices;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@ApplicationScoped
public class RaServicesImpl implements RaServices {

    private final Set<String> emProcessamento = ConcurrentHashMap.newKeySet();

    private final JiraClient jiraClient;
    private final ObjectMapper objectMapper;
    private final IAServices iaServices;
    private final GridClient gridClient;
    private final VtigerServices vtigerServices;
    private final WhatsappClient whatsappClient;
    private RADataProjection ra;

    public RaServicesImpl(JiraClient jiraClient, ObjectMapper objectMapper,
                          GridClient gridClient, IAServices iaServices, VtigerServices vtigerServices, WhatsappClient whatsappClient) {
        this.jiraClient = jiraClient;
        this.objectMapper = objectMapper;
        this.iaServices = iaServices;
        this.gridClient = gridClient;
        this.vtigerServices = vtigerServices;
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
            String textoIA = gerarTextoParaIA(dadosRequisicao);
            Log.info(textoIA);
            String iaResponse = iaServices.solicitarAprovacaoIA(textoIA, gridData);
            if (iaResponse == null || iaResponse.isEmpty()) {
                Log.error("IA não retornou uma resposta para a RA: " + dadosRequisicao.chave());
                return "Não foi possível receber retorno da IA";
            }
            return processarResultadoIA(iaResponse, dadosRequisicao, gridData);
        } finally {
            emProcessamento.remove(raChave);
        }
    }

    private String gerarTextoParaIA(RequisicaoProjection dadosRequisicao) {
        return "Dados da requisição: " +
                "Link OS MÃE: " + dadosRequisicao.descricao() + ", " +
                "Número SIPAC: " + dadosRequisicao.sipac() + ", " +
                "Descrição SIPAC: " + dadosRequisicao.SIPACDescricao() + ", " +
                "Número da OS: " + dadosRequisicao.chave() + ", " +
                "Descrição OS: " + dadosRequisicao.OSDescricao() + ", " +
                "Justificativa: " + dadosRequisicao.JustificativaDescricao() + ", " +
                "Criador da requisição: " + dadosRequisicao.displayName();
    }


    private String processarResultadoIA(String iaResponse, RequisicaoProjection dadosRequisicao, GridDataProjection gridData) {
       String respostaLimpa = iaServices.limpezaResposta(iaResponse).toString();
        switch (respostaLimpa) {
            case "Aprovado":
                return processarAprovacao(dadosRequisicao, gridData, iaResponse);
            case "Rejeitado":
                Log.info("Solicitação rejeitada pela IA. Notificar Gabriel pelo WhatsApp.");
                notificarRejeicao(dadosRequisicao.chave(), iaResponse);
                return iaResponse;
            default:
                Log.error("Resposta inesperada da IA: " + iaResponse);
                throw new IntegracaoException("Resposta inesperada da IA: " + iaResponse);
        }
    }

    private String processarAprovacao(RequisicaoProjection dadosRequisicao, GridDataProjection gridData, String iaResponse) {
        Log.info("Solicitação aprovada pela IA. Enviando aprovação para o Jira...");
        String approvalId = obterAprovacaoPendente(dadosRequisicao.chave());
        Log.info("Approval ID obtido do Jira: " + approvalId);
        if (approvalId == null) {
            Log.info("Aprovação já realizada ou não disponível para: " + dadosRequisicao.chave());
            return "Aprovação não disponível no Jira para: " + dadosRequisicao.chave();
        }
        String approveResponse = jiraClient.approveRequest(dadosRequisicao.chave(), approvalId);
        Log.info(approveResponse);

        String vtigerResponse = vtigerServices.criarCotacao(dadosRequisicao.summary(), dadosRequisicao.chave(), dadosRequisicao.displayName(), gridData);
        Log.info(vtigerResponse);
        whatsappClient.sendMessage(dadosRequisicao.chave(), iaResponse);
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


    private void notificarRejeicao(String chave, String mensagem) {
        Log.info("Notificando rejeição para Gabriel via WhatsApp. Chave: " + chave + " | Mensagem: " + mensagem);
        whatsappClient.sendMessage(chave, mensagem);
    }


    public GridDataProjection getGridData(String raChave) {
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

    public RequisicaoProjection buscarDadosRequisicao(String raChave) {
        try {
            String body = jiraClient.getOs(raChave);
            // Log.info("Resposta bruta do Jira para " + raChave + ": " + body);
            RADataProjection ra = objectMapper.readValue(body, RADataProjection.class);
            Log.info("Fields mapeados: Número da OS=" + ra.fields().customfield_10284()
                    + " | Número SIPAC=" + ra.fields().customfield_10283()
                    + " | Descrição OS=" + ra.fields().customfield_10286()
                    + " | Descrição SIPAC=" + ra.fields().customfield_10285()
                    + " | Justificativa=" + ra.fields().customfield_10287()
                    + " | description=" + ra.fields().description()
                    + " | creator=" + ra.fields().creator());
            String descricao = ra.fields().description().extractPlainText();
            String OSDescricao = ra.fields().customfield_10286().extractPlainText();
            String SIPACDescricao = ra.fields().customfield_10285().extractPlainText();
            String justificativaDescricao = ra.fields().customfield_10287().extractPlainText();
            String NumeroOS = ra.fields().customfield_10284();
            String NumeroSIPAC = ra.fields().customfield_10283();
            // String osChave = ra.fields().description().extractOsChave();
            // String sipac = ra.fields().description().extractSipac();
            String tituloQUO = criaResumoVtigerQUO(NumeroSIPAC, NumeroOS);
            String displayName = ra.fields().creator().displayName();
            Log.info("Requisição: chave=" + raChave + " osChave=" + NumeroOS + " sipac=" + NumeroSIPAC + "Título QUO=" + tituloQUO + " Descricao=" + descricao +
                    " DescricaoSIPAC=" + SIPACDescricao + " DescricaoOS=" + OSDescricao + " Justificativa=" + justificativaDescricao + " DisplayName=" + displayName
            );
            return new RequisicaoProjection(raChave, NumeroOS, NumeroSIPAC, tituloQUO, descricao, displayName, SIPACDescricao, OSDescricao, justificativaDescricao);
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

        if (texto.equals("NAO") || texto.equals("NÃO") ) {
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
