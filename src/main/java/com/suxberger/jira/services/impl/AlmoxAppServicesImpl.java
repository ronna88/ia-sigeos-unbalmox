package com.suxberger.jira.services.impl;

import com.suxberger.jira.clients.AlmoxAppClient;
import com.suxberger.jira.clients.WhatsappClient;
import com.suxberger.jira.exception.AlmoxException;
import com.suxberger.jira.projection.AlmoxResultado;
import com.suxberger.jira.projection.GridDataProjection;
import com.suxberger.jira.projection.ReprocessamentoResultado;
import com.suxberger.jira.projection.ReprocessamentoResultado.Situacao;
import com.suxberger.jira.projection.RequisicaoProjection;
import com.suxberger.jira.services.AlmoxAppServices;
import com.suxberger.jira.services.RaServices;
import com.suxberger.jira.util.GridUtil;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.context.ManagedExecutor;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@ApplicationScoped
public class AlmoxAppServicesImpl implements AlmoxAppServices {

    private final Set<String> emProcessamento = ConcurrentHashMap.newKeySet();

    private final AlmoxAppClient almoxAppClient;
    private final RaServices raServices;
    private final WhatsappClient whatsappClient;
    private final ManagedExecutor executor;
    private final boolean habilitado;

    public AlmoxAppServicesImpl(AlmoxAppClient almoxAppClient, RaServices raServices,
                                WhatsappClient whatsappClient, ManagedExecutor executor,
                                @ConfigProperty(name = "almox.enabled", defaultValue = "false") boolean habilitado) {
        this.almoxAppClient = almoxAppClient;
        this.raServices = raServices;
        this.whatsappClient = whatsappClient;
        this.executor = executor;
        this.habilitado = habilitado;
    }

    @Override
    public void enviarEmParalelo(RequisicaoProjection requisicao, GridDataProjection gridData) {
        if (!habilitado) {
            Log.debug("Integração com o Trakis desligada (almox.enabled=false). RA " + requisicao.chave() + " não enviada.");
            return;
        }
        try {
            executor.execute(() -> processarSemPropagar(requisicao, gridData));
        } catch (Exception e) {
            Log.error("Não foi possível despachar o envio ao Trakis da RA " + requisicao.chave(), e);
            avisar(requisicao.chave(), "Não foi possível despachar o envio ao Trakis. A requisição NÃO foi criada; reprocesse.");
        }
    }

    // Roda fora da thread do webhook: nada aqui pode escapar nem atrasar a resposta.
    private void processarSemPropagar(RequisicaoProjection requisicao, GridDataProjection gridData) {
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
            avisar(requisicao.chave(), mensagemParaWhatsapp(e.getTipo()));
        } catch (Exception e) {
            Log.error("Erro inesperado ao criar requisição no Trakis para a RA " + requisicao.chave(), e);
            avisar(requisicao.chave(), "Erro inesperado ao criar a requisição no Trakis. Consulte os logs.");
        }
    }

    @Override
    public ReprocessamentoResultado reprocessarRequisicao(String raChave) {
        if (!habilitado) {
            return new ReprocessamentoResultado(Situacao.DESLIGADO,
                    "Integração com o Trakis desligada (almox.enabled=false)");
        }
        if (!emProcessamento.add(raChave)) {
            Log.warn("Requisição duplicada ignorada no bypass do Trakis - já em processamento: " + raChave);
            return new ReprocessamentoResultado(Situacao.EM_PROCESSAMENTO,
                    "Requisição já está sendo processada: " + raChave);
        }
        try {
            if (!raServices.estaAprovadaNoJira(raChave)) {
                return new ReprocessamentoResultado(Situacao.NAO_APROVADA, "RA ainda não aprovada no Jira");
            }
            // Leitura sem notificar: um erro aqui não é "recusa" da RA, o operador vê o resultado na resposta.
            RequisicaoProjection requisicao = raServices.buscarDadosRequisicaoSemNotificar(raChave);
            if (semEmailDoSolicitante(requisicao)) {
                return new ReprocessamentoResultado(Situacao.SEM_EMAIL,
                        "RA " + raChave + " sem e-mail do solicitante. Trakis não foi chamado.");
            }
            GridDataProjection gridData = GridUtil.somarRepetidos(raServices.getGridDataSemNotificar(raChave), raChave);
            AlmoxResultado resultado = almoxAppClient.criarRequisicao(requisicao, gridData);
            avisarSeItensDivergem(raChave, resultado);
            return new ReprocessamentoResultado(resultado.duplicada() ? Situacao.JA_EXISTIA : Situacao.CRIADA,
                    descrever(raChave, resultado));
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

    // Só tipo do erro + mensagem curta: sem corpo cru do Trakis, sem e-mail do solicitante.
    private String mensagemParaWhatsapp(AlmoxException.Tipo tipo) {
        return switch (tipo) {
            case SOLICITANTE_NAO_ENCONTRADO ->
                    "Solicitante sem cadastro no Trakis. Cadastre o usuário e reprocesse.";
            case PRODUTO_NAO_ENCONTRADO -> "Produto do grid não encontrado no Trakis. Verifique o cadastro.";
            case ESTOQUE_INSUFICIENTE -> "Estoque insuficiente no Trakis.";
            case NAO_AUTORIZADO -> "Token do Trakis inválido ou sem permissão.";
            case LIMITE_REQUISICOES -> "Limite de requisições do Trakis atingido. Reprocesse.";
            case INDISPONIVEL -> "Trakis indisponível (erro, timeout ou rede). Reprocesse.";
            case PAYLOAD_INVALIDO -> "Dados da RA recusados pelo Trakis. Consulte os logs.";
            case CONFIGURACAO_AUSENTE -> "Integração com o Trakis mal configurada. Consulte os logs.";
            case RESPOSTA_INESPERADA -> "Resposta inesperada do Trakis. Consulte os logs.";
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
