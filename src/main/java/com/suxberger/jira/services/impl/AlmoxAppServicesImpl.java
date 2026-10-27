package com.suxberger.jira.services.impl;

import com.suxberger.jira.clients.AlmoxAppClient;
import com.suxberger.jira.clients.WhatsappClient;
import com.suxberger.jira.exception.AlmoxException;
import com.suxberger.jira.projection.AlmoxResultado;
import com.suxberger.jira.projection.GridDataProjection;
import com.suxberger.jira.projection.RequisicaoProjection;
import com.suxberger.jira.services.AlmoxAppServices;
import com.suxberger.jira.services.RaServices;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@ApplicationScoped
public class AlmoxAppServicesImpl implements AlmoxAppServices {

    private final Set<String> emProcessamento = ConcurrentHashMap.newKeySet();

    private final AlmoxAppClient almoxAppClient;
    private final RaServices raServices;
    private final WhatsappClient whatsappClient;
    private final boolean habilitado;

    public AlmoxAppServicesImpl(AlmoxAppClient almoxAppClient, RaServices raServices,
                                WhatsappClient whatsappClient,
                                @ConfigProperty(name = "almox.enabled", defaultValue = "false") boolean habilitado) {
        this.almoxAppClient = almoxAppClient;
        this.raServices = raServices;
        this.whatsappClient = whatsappClient;
        this.habilitado = habilitado;
    }

    @Override
    public void enviarEmParalelo(RequisicaoProjection requisicao, GridDataProjection gridData) {
        if (!habilitado) {
            Log.debug("Integração com o Trakis desligada (almox.enabled=false). RA " + requisicao.chave() + " não enviada.");
            return;
        }
        try {
            if (semEmailDoSolicitante(requisicao)) {
                Log.warn("RA " + requisicao.chave() + " sem e-mail do solicitante. Trakis não foi chamado.");
                avisar(requisicao.chave(), "A RA não tem e-mail do solicitante (reporter/creator). "
                        + "A requisição NÃO foi criada no Trakis.");
                return;
            }
            AlmoxResultado resultado = almoxAppClient.criarRequisicao(requisicao, gridData);
            avisarSeItensDivergem(requisicao.chave(), resultado);
        } catch (AlmoxException e) {
            Log.error("Falha ao criar requisição no Trakis para a RA " + requisicao.chave()
                    + " [" + e.getTipo() + "]: " + e.getMessage(), e);
            avisar(requisicao.chave(), mensagemParaWhatsapp(e));
        } catch (Exception e) {
            Log.error("Erro inesperado ao criar requisição no Trakis para a RA " + requisicao.chave(), e);
            avisar(requisicao.chave(), "Erro inesperado ao criar a requisição no Trakis: " + e.getMessage());
        }
    }

    @Override
    public String reprocessarRequisicao(String raChave) {
        if (!habilitado) {
            return "Integração com o Trakis desligada (almox.enabled=false)";
        }
        if (!emProcessamento.add(raChave)) {
            Log.warn("Requisição duplicada ignorada no bypass do Trakis - já em processamento: " + raChave);
            return "Requisição já está sendo processada: " + raChave;
        }
        try {
            RequisicaoProjection requisicao = raServices.buscarDadosRequisicao(raChave);
            if (semEmailDoSolicitante(requisicao)) {
                avisar(raChave, "A RA não tem e-mail do solicitante (reporter/creator). "
                        + "A requisição NÃO foi criada no Trakis.");
                return "RA " + raChave + " sem e-mail do solicitante. Trakis não foi chamado.";
            }
            GridDataProjection gridData = raServices.getGridData(raChave);
            AlmoxResultado resultado = almoxAppClient.criarRequisicao(requisicao, gridData);
            avisarSeItensDivergem(raChave, resultado);
            return descrever(raChave, resultado);
        } finally {
            emProcessamento.remove(raChave);
        }
    }

    private boolean semEmailDoSolicitante(RequisicaoProjection requisicao) {
        return requisicao.requesterEmail() == null || requisicao.requesterEmail().isBlank();
    }

    private void avisarSeItensDivergem(String raChave, AlmoxResultado resultado) {
        if (resultado.itensDivergentes()) {
            Log.warn("RA " + raChave + " já existia no Trakis (id=" + resultado.id() + ") com itens diferentes.");
            avisar(raChave, "A RA já tinha requisição no Trakis (id " + resultado.id()
                    + ") com itens DIFERENTES dos atuais. Nada foi alterado; confira manualmente.");
        }
    }

    private String descrever(String raChave, AlmoxResultado resultado) {
        String situacao = resultado.duplicada() ? "já existia" : "criada";
        return "Requisição " + situacao + " no Trakis para a RA " + raChave + ": id=" + resultado.id()
                + " status=" + resultado.status();
    }

    private String mensagemParaWhatsapp(AlmoxException e) {
        String detalhe = " Detalhe: " + e.getMessage();
        return switch (e.getTipo()) {
            case SOLICITANTE_NAO_ENCONTRADO ->
                    "Solicitante sem cadastro no Trakis (e-mail não encontrado). Cadastre o usuário e reprocesse em /almox." + detalhe;
            case PRODUTO_NAO_ENCONTRADO ->
                    "Produto do grid não encontrado no Trakis. Verifique o cadastro (externalId)." + detalhe;
            case ESTOQUE_INSUFICIENTE -> "Estoque insuficiente no Trakis para a requisição." + detalhe;
            case NAO_AUTORIZADO -> "Token do Trakis inválido ou sem permissão. Verifique ALMOX_TOKEN." + detalhe;
            case LIMITE_REQUISICOES -> "Limite de requisições do Trakis atingido. Reprocesse em /almox." + detalhe;
            case INDISPONIVEL -> "Trakis indisponível (erro, timeout ou falha de rede). Reprocesse em /almox." + detalhe;
            case PAYLOAD_INVALIDO -> "Dados da RA recusados pelo Trakis (payload inválido)." + detalhe;
            case CONFIGURACAO_AUSENTE -> "Integração com o Trakis mal configurada." + detalhe;
            case RESPOSTA_INESPERADA -> "Resposta inesperada do Trakis." + detalhe;
        };
    }

    private void avisar(String raChave, String mensagem) {
        try {
            whatsappClient.sendAlert(raChave, "Trakis: " + mensagem);
        } catch (Exception e) {
            Log.error("Falha ao avisar no WhatsApp sobre o Trakis (RA " + raChave + ")", e);
        }
    }
}
