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
import com.suxberger.jira.exception.ValidacaoRaException;
import com.suxberger.jira.projection.ApprovalStatusProjection;
import com.suxberger.jira.projection.GridDataProjection;
import com.suxberger.jira.projection.RADataProjection;
import com.suxberger.jira.projection.RequisicaoProjection;
import com.suxberger.jira.services.AlmoxAppServices;
import com.suxberger.jira.services.IAServices;
import com.suxberger.jira.services.RaServices;
import com.suxberger.jira.services.VtigerServices;
import com.suxberger.jira.util.GridUtil;
import com.suxberger.jira.util.SipacUtil;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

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
    private final AlmoxAppServices almoxAppServices;
    private final boolean vtigerHabilitado;

    public RaServicesImpl(JiraClient jiraClient, ObjectMapper objectMapper,
                          GridClient gridClient, IAServices iaServices, VtigerServices vtigerServices, WhatsappClient whatsappClient,
                          AlmoxAppServices almoxAppServices,
                          @ConfigProperty(name = "vtiger.enabled", defaultValue = "true") boolean vtigerHabilitado) {
        this.jiraClient = jiraClient;
        this.objectMapper = objectMapper;
        this.iaServices = iaServices;
        this.gridClient = gridClient;
        this.vtigerServices = vtigerServices;
        this.whatsappClient = whatsappClient;
        this.almoxAppServices = almoxAppServices;
        this.vtigerHabilitado = vtigerHabilitado;
    }

    @Override
    public Object entradaProcessamento(String raChave) {
        if (!emProcessamento.add(raChave)) {
            Log.warn("Requisição duplicada ignorada - já em processamento: " + raChave);
            return "Requisição já está sendo processada: " + raChave;
        }
        try {
            RequisicaoProjection dadosRequisicao = buscarDadosRequisicao(raChave);
            String aprovacaoInicial = iaServices.aprovacaoSIPACeOS("Resumo: "+dadosRequisicao.summary() + " Descrição: "+ dadosRequisicao.descricao());
            if (aprovacaoInicial == null || aprovacaoInicial.toLowerCase().contains("reprovado")) {
                notificarRejeicao(dadosRequisicao.chave(), "Solicitação rejeitada pela IA na avaliação inicial. Notificar Gabriel pelo WhatsApp." + aprovacaoInicial);
                Log.error("Solicitação rejeitada pela IA na avaliação inicial para RA: " + dadosRequisicao.chave());
                Log.error("Resposta da IA na avaliação inicial: " + aprovacaoInicial);
                return "Solicitação rejeitada pela IA na avaliação inicial.";
            }
            // Soma materiais repetidos uma única vez: IA, Trakis e Vtiger recebem a mesma lista.
            GridDataProjection gridData = GridUtil.somarRepetidos(getGridData(dadosRequisicao.chave()), dadosRequisicao.chave());
            String iaResponse = iaServices.solicitarAprovacaoIA(dadosRequisicao.descricao(), gridData);
            if (iaResponse == null || iaResponse.isEmpty()) {
                Log.error("IA não retornou uma resposta para a RA: " + dadosRequisicao.chave());
                return "Não foi possível receber retorno da IA";
            }
            return processarResultadoIA(iaResponse, dadosRequisicao, gridData);
        } finally {
            emProcessamento.remove(raChave);
        }
    }


    private String processarResultadoIA(String iaResponse, RequisicaoProjection dadosRequisicao, GridDataProjection gridData) {
       String respostaLimpa = iaServices.limpezaResposta(iaResponse).toString();
        switch (respostaLimpa) {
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

    private String processarAprovacao(RequisicaoProjection dadosRequisicao, GridDataProjection gridData) {
        Log.info("Solicitação aprovada pela IA. Enviando aprovação para o Jira...");
        String approvalId = obterAprovacaoPendente(dadosRequisicao.chave());
        Log.info("Approval ID obtido do Jira: " + approvalId);
        if (approvalId == null) {
            Log.info("Aprovação já realizada ou não disponível para: " + dadosRequisicao.chave());
            return "Aprovação não disponível no Jira para: " + dadosRequisicao.chave();
        }
        String approveResponse = jiraClient.approveRequest(dadosRequisicao.chave(), approvalId);
        Log.info(approveResponse);

        // Trakis primeiro (assíncrono, nunca propaga): uma falha do Vtiger abaixo não impede o envio.
        almoxAppServices.enviarEmParalelo(dadosRequisicao, gridData);

        return criarCotacaoNoVtiger(dadosRequisicao, gridData);
    }

    // Com vtiger.enabled=false a cotação não é criada; o restante do fluxo (Jira e Trakis) segue normalmente.
    private String criarCotacaoNoVtiger(RequisicaoProjection dadosRequisicao, GridDataProjection gridData) {
        if (!vtigerHabilitado) {
            Log.info("Vtiger desligado (VTIGER_ENABLED=false), cotação não criada para " + dadosRequisicao.chave());
            return "Solicitação aprovada; Vtiger desligado, cotação não criada para " + dadosRequisicao.chave();
        }
        String vtigerResponse = vtigerServices.criarCotacao(dadosRequisicao.summary(), dadosRequisicao.chave(), dadosRequisicao.displayName(), gridData);
        Log.info(vtigerResponse);
        return "Solicitação aprovada e cotação criada no Vtiger: " + vtigerResponse;
    }

    @Override
    public boolean estaAprovadaNoJira(String raChave) {
        try {
            ApprovalStatusProjection status = objectMapper.readValue(jiraClient.getApprovalStatus(raChave),
                    ApprovalStatusProjection.class);
            return status != null && status.values() != null && !status.values().isEmpty()
                    && "approved".equals(status.values().get(0).finalDecision());
        } catch (JsonProcessingException e) {
            throw new JiraException("Falha ao mapear resposta de status de aprovação do Jira", e);
        }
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


    @Override
    public GridDataProjection getGridData(String raChave) {
        return lerGridData(raChave, true);
    }

    @Override
    public GridDataProjection getGridDataSemNotificar(String raChave) {
        return lerGridData(raChave, false);
    }

    private GridDataProjection lerGridData(String raChave, boolean notificar) {
        String responseGrid = gridClient.getGridData(raChave);
        Log.debug("Grid raw response: " + responseGrid);
        try {
            GridDataProjection gridData = objectMapper.readValue(responseGrid, GridDataProjection.class);
            Log.info("Grid parsed - rows: " + gridData.rows().size());
            gridData.rows().forEach(row -> {
                if (row.columns().desc() == null) {
                    notificarSe(notificar, raChave, "Grid de materiais inválido. Existe uma linha a mais em branco!");
                    throw new ValidacaoRaException("Grid de materiais inválido!");
                }
            });
            return gridData;
        } catch (JsonProcessingException e) {
            notificarSe(notificar, raChave, "Erro ao processar dados do Grid para a RA: " + raChave);
            throw new JiraException("Falha ao mapear resposta do Grid", e);
        }
    }

    @Override
    public RequisicaoProjection buscarDadosRequisicao(String raChave) {
        return lerRequisicao(raChave, true);
    }

    @Override
    public RequisicaoProjection buscarDadosRequisicaoSemNotificar(String raChave) {
        return lerRequisicao(raChave, false);
    }

    private void notificarSe(boolean notificar, String chave, String mensagem) {
        if (notificar) {
            notificarRejeicao(chave, mensagem);
        }
    }

    private RequisicaoProjection lerRequisicao(String raChave, boolean notificar) {
        try {
            String body = jiraClient.getOs(raChave);
            RADataProjection ra = objectMapper.readValue(body, RADataProjection.class);
            String descricao = ra.fields().description().extractPlainText();
            String osChave = ra.fields().description().extractOsChave();
            String sipac = ra.fields().description().extractSipac();
            String tituloQUO = criaResumoVtigerQUO(sipac, osChave);
            String displayName = ra.fields().displayNameSolicitante();
            if (!SipacUtil.semSipac(sipac)) {
                // SIPAC NAO é NULL e nao tem escrito NAO
                // o sipac tem que existir no resumo da ra
                Log.info("SIPAC extraído da descrição: " + sipac);
                Log.info("Resumo: " + ra.fields().summary());
                if (!ra.fields().summary().contains(sipac)) {
                    Log.info("SIPAC não presente no resumo da RA");
                    notificarSe(notificar, raChave, "SIPAC extraído da descrição não corresponde ao SIPAC presente no resumo da RA. Verifique a RA: " + raChave);
                    throw new ValidacaoRaException("SIPAC extraído da descrição não corresponde ao SIPAC presente no resumo da RA. Verifique a RA: " + raChave);
                }
            }
            Log.info("Requisição: chave=" + raChave + " osChave=" + osChave + " sipac=" + sipac + "Título QUO=" + tituloQUO + " Descricao=" + descricao);
            String requesterEmail = ra.fields().emailSolicitante();
            return new RequisicaoProjection(raChave, osChave, sipac, tituloQUO, descricao, displayName, requesterEmail);
        } catch (ValidacaoRaException e) {
            if (!notificar) {
                throw e; // reprocessamento: o operador recebe o motivo da validação
            }
            Log.error("Erro de integração ao buscar dados da RA: " + raChave, e);
            notificarRejeicao(raChave, "Erro de integração ao buscar dados da RA: " + raChave);
            throw new JiraException("Erro de integração ao buscar dados da RA: " + raChave, e);
        } catch (IntegracaoException e) {
            Log.error("Erro de integração ao buscar dados da RA: " + raChave, e);
            notificarSe(notificar, raChave, "Erro de integração ao buscar dados da RA: " + raChave);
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
