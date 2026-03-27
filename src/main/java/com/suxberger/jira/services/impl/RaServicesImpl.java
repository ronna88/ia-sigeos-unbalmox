package com.suxberger.jira.services.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suxberger.ai.ApprovalAgent;
import com.suxberger.jira.clients.GridClient;
import com.suxberger.jira.clients.JiraClient;
import com.suxberger.jira.clients.VtigerClient;
import com.suxberger.jira.clients.WhatsappClient;
import com.suxberger.jira.projection.ApprovalStatusProjection;
import com.suxberger.jira.projection.GridDataProjection;
import com.suxberger.jira.projection.RADataProjection;
import com.suxberger.jira.services.RaServices;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class RaServicesImpl implements RaServices {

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
    public Object getRADataProjection(String chave) {

        try {
            String body = jiraClient.getOs(chave);
            RADataProjection ra = objectMapper.readValue(body, RADataProjection.class);

            /**
             * Extrai a chave da Ordem de Serviço e o número SIPAC da descrição.
             */
            String osChave = ra.fields().description().extractOsChave();
            String sipac = ra.fields().description().extractSipac();
            String raSummary = ra.fields().summary();
            Log.debug("osChave: " + osChave + " | SIPAC: " + sipac);

            /**
             * Busca os materiais da requisição para enriquecer a solicitação de aprovação da AI.
             */
            String responseGrid = gridClient.getGridData(ra.key());
            Log.debug("Grid raw response: " + responseGrid);
            GridDataProjection gridData = objectMapper.readValue(responseGrid, GridDataProjection.class);
            Log.debug("Grid parsed - rows: " + gridData.rows().size());
            for (GridDataProjection.RowsProjection row : gridData.rows()) {
                Log.debug("Grid row parsed - id_vtiger: " + row.columns().id_vtiger()
                        + " | desc.productid: " + row.columns().desc().productid()
                        + " | qtde: " + row.columns().qtde()
                        + " | desc: " + row.columns().desc().label());
            }

            /**
             * Extrai a descrição da RA para enriquecer a solicitação de aprovação da AI.
             */
            String raDescription = ra.fields().description().extractPlainText();

            String approvalRequest =
                    String.format("Solicitação de aprovação para a Requisição de materiais. " +
                            "Considere essas solicitações para avaliar os materiais: %s" +
                            "Materiais solicitados: %s", raDescription, gridData);

            Log.debug("Approval Request: " + approvalRequest);

            /**
             * Solicitar a aprovação da AI.
             */
            String iaResponse = approvalAgent.ask(approvalRequest);
            Log.debug("IAResponse: " + iaResponse);

            /**
             * Limpa o retorno pegando somente a parte de aprovação ou rejeição, removendo a justificativa para facilitar o entendimento do resultado.
             */
            if (iaResponse.startsWith("Aprovado:")) {
                String approvalStatusResponse = jiraClient.getApprovalStatus(ra.key());
                Log.debug("Approval Status: " + approvalStatusResponse);
                ApprovalStatusProjection approvalStatus = objectMapper.readValue(approvalStatusResponse, ApprovalStatusProjection.class);
                Log.debug("Status de aprovação no Jira: " + approvalStatus);
                if (approvalStatus != null && !approvalStatus.values().isEmpty()
                        && approvalStatus.values().get(0).finalDecision().equals("pending")
                        && approvalStatus.values().get(0).canAnswerApproval()) {

                    /**
                     * Envia a aprovação para o Jira, transicionando o status para retirada autorizada.
                     */
                    jiraClient.approveRequest(ra.key(), approvalStatus.values().get(0).id());

                    /**
                     * Cria a cotação no Vtiger com os itens do grid da requisição aprovada.
                     */
                    String vtigerResponse = vtigerClient.criarCotacao(raSummary, ra.key(), gridData);
                    Log.debug("Vtiger cotação criada: " + vtigerResponse);
                    return "Solicitação aprovada e cotação criada no Vtiger: " + vtigerResponse;
                }
            } else if (iaResponse.startsWith("Rejeitado:")) {
                // TODO: implementar o envio pelo whatsapp da notificação para o Gabriel
                Log.info("Solicitação rejeitada pela IA. Notificar Gabriel pelo WhatsApp.");
                Log.info(iaResponse);
                whatsappClient.sendMessage(ra.key(), iaResponse);
            } else {
                Log.error(iaResponse);
                throw new RuntimeException(iaResponse);
            }

            return iaResponse;
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Falha ao mapear resposta do Jira", e);
        }
    }


    private String getOSData(String chave) {
        String body = jiraClient.getOs(chave);
        try {
            RADataProjection ra = objectMapper.readValue(body, RADataProjection.class);
            Log.info("RADataProjection: " + ra);
            String descricao = ra.fields().description().extractPlainText();
            Log.info("Descricao extraida: " + descricao);

            return String.format("Chave: %s, Descricao: %s", ra.key(), descricao);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Falha ao mapear resposta do Jira", e);
        }
    }


}
