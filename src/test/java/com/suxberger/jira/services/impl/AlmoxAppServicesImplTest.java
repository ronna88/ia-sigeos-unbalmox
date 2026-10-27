package com.suxberger.jira.services.impl;

import com.suxberger.jira.clients.AlmoxAppClient;
import com.suxberger.jira.clients.WhatsappClient;
import com.suxberger.jira.exception.AlmoxException;
import com.suxberger.jira.exception.AlmoxException.Tipo;
import com.suxberger.jira.exception.JiraException;
import com.suxberger.jira.projection.ReprocessamentoResultado.Situacao;
import com.suxberger.jira.projection.AlmoxResultado;
import com.suxberger.jira.projection.GridDataProjection;
import com.suxberger.jira.projection.RequisicaoProjection;
import com.suxberger.jira.services.RaServices;
import org.eclipse.microprofile.context.ManagedExecutor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AlmoxAppServicesImplTest {

    private static final GridDataProjection GRID = new GridDataProjection(List.of());

    private AlmoxAppClient client;
    private WhatsappClient whatsapp;
    private RaServices raServices;
    private ManagedExecutor executor;

    @BeforeEach
    void preparar() {
        client = mock(AlmoxAppClient.class);
        whatsapp = mock(WhatsappClient.class);
        raServices = mock(RaServices.class);
        executor = mock(ManagedExecutor.class);
        when(raServices.estaAprovadaNoJira(anyString())).thenReturn(true);
        doAnswer(inv -> {
            ((Runnable) inv.getArgument(0)).run();
            return null;
        }).when(executor).execute(any(Runnable.class));
    }

    private AlmoxAppServicesImpl servico(boolean habilitado) {
        return new AlmoxAppServicesImpl(client, raServices, whatsapp, executor, habilitado);
    }

    private RequisicaoProjection ra(String email) {
        return new RequisicaoProjection("RA-1", "UNB-1", "", "UNB-1", "d", "Maria", email);
    }

    @Test
    void flagDesligadaNaoChamaNada() {
        servico(false).enviarEmParalelo(ra("a@unb.br"), GRID);

        verifyNoInteractions(client, whatsapp);
    }

    @Test
    void semEmailNaoChamaClientEAvisaNoWhatsapp() {
        servico(true).enviarEmParalelo(ra(" "), GRID);

        verify(client, never()).criarRequisicao(any(), any());
        verify(whatsapp).sendAlert(eq("RA-1"), contains("e-mail"));
    }

    @Test
    void excecaoDoClientNaoPropagaEAvisaNoWhatsapp() {
        when(client.criarRequisicao(any(), any()))
                .thenThrow(new AlmoxException(Tipo.SOLICITANTE_NAO_ENCONTRADO, "sem usuario"));

        assertDoesNotThrow(() -> servico(true).enviarEmParalelo(ra("a@unb.br"), GRID));

        verify(whatsapp).sendAlert(eq("RA-1"), contains("sem cadastro"));
    }

    @Test
    void excecaoInesperadaNaoPropaga() {
        when(client.criarRequisicao(any(), any())).thenThrow(new IllegalStateException("boom"));

        assertDoesNotThrow(() -> servico(true).enviarEmParalelo(ra("a@unb.br"), GRID));

        verify(whatsapp).sendAlert(eq("RA-1"), contains("inesperado"));
    }

    @Test
    void falhaDoWhatsappTambemNaoPropaga() {
        when(client.criarRequisicao(any(), any())).thenThrow(new AlmoxException(Tipo.INDISPONIVEL, "fora"));
        doThrow(new RuntimeException("whatsapp fora")).when(whatsapp).sendAlert(anyString(), anyString());

        assertDoesNotThrow(() -> servico(true).enviarEmParalelo(ra("a@unb.br"), GRID));

        verify(client).criarRequisicao(any(), any());
        verify(whatsapp).sendAlert(eq("RA-1"), anyString());
    }

    @Test
    void mensagemDoWhatsappNaoVazaEmailNemCorpoDoTrakis() {
        when(client.criarRequisicao(any(), any())).thenThrow(
                new AlmoxException(Tipo.SOLICITANTE_NAO_ENCONTRADO, "sem usuario a@unb.br corpo cru"));

        servico(true).enviarEmParalelo(ra("a@unb.br"), GRID);

        verify(whatsapp).sendAlert(eq("RA-1"), org.mockito.ArgumentMatchers.argThat(m ->
                !m.contains("a@unb.br") && !m.contains("corpo cru")));
    }

    @Test
    void enviarEmParaleloNaoBloqueiaAThreadDoChamador() throws Exception {
        CountDownLatch liberar = new CountDownLatch(1);
        CountDownLatch terminou = new CountDownLatch(1);
        when(client.criarRequisicao(any(), any())).thenAnswer(inv -> {
            liberar.await(5, TimeUnit.SECONDS);
            terminou.countDown();
            return new AlmoxResultado("id", "APROVADA", false, null);
        });
        doAnswer(inv -> {
            new Thread((Runnable) inv.getArgument(0)).start();
            return null;
        }).when(executor).execute(any(Runnable.class));

        servico(true).enviarEmParalelo(ra("a@unb.br"), GRID);

        assertEquals(1, terminou.getCount(), "retornou antes de o client terminar");
        liberar.countDown();
        assertTrue(terminou.await(5, TimeUnit.SECONDS));
    }

    @Test
    void falhaAoDespacharNaoPropaga() {
        doThrow(new java.util.concurrent.RejectedExecutionException("cheio")).when(executor).execute(any(Runnable.class));

        assertDoesNotThrow(() -> servico(true).enviarEmParalelo(ra("a@unb.br"), GRID));

        verify(whatsapp).sendAlert(eq("RA-1"), contains("despachar"));
    }

    @Test
    void reprocessamentoDeRaNaoAprovadaNoJiraNaoLeNemEnviaNada() {
        when(raServices.estaAprovadaNoJira("RA-1")).thenReturn(false);

        var r = servico(true).reprocessarRequisicao("RA-1");

        assertEquals(Situacao.NAO_APROVADA, r.situacao());
        assertEquals("RA ainda não aprovada no Jira", r.mensagem());
        verifyNoInteractions(client, whatsapp);
        verify(raServices, never()).buscarDadosRequisicaoSemNotificar(anyString());
    }

    @Test
    void avisaQuandoRaDuplicadaTemItensDiferentes() {
        when(client.criarRequisicao(any(), any())).thenReturn(new AlmoxResultado("id1", "APROVADA", true, false));

        servico(true).enviarEmParalelo(ra("a@unb.br"), GRID);

        verify(whatsapp).sendAlert(eq("RA-1"), contains("DIFERENTES"));
    }

    @Test
    void naoAvisaQuandoCriadaComSucesso() {
        when(client.criarRequisicao(any(), any())).thenReturn(new AlmoxResultado("id1", "APROVADA", false, null));

        servico(true).enviarEmParalelo(ra("a@unb.br"), GRID);

        verifyNoInteractions(whatsapp);
    }

    @Test
    void reprocessamentoPropagaErroDoClient() {
        when(raServices.buscarDadosRequisicaoSemNotificar("RA-1")).thenReturn(ra("a@unb.br"));
        when(raServices.getGridDataSemNotificar("RA-1")).thenReturn(GRID);
        when(client.criarRequisicao(any(), any())).thenThrow(new AlmoxException(Tipo.INDISPONIVEL, "fora"));

        assertThrows(AlmoxException.class, () -> servico(true).reprocessarRequisicao("RA-1"));
    }

    @Test
    void reprocessamentoComFlagDesligadaRetornaDesligadoSemBuscarNada() {
        var r = servico(false).reprocessarRequisicao("RA-1");

        assertEquals(Situacao.DESLIGADO, r.situacao());
        verifyNoInteractions(client, raServices);
    }

    @Test
    void reprocessamentoSemEmailRetornaSemEmail() {
        when(raServices.buscarDadosRequisicaoSemNotificar("RA-1")).thenReturn(ra(null));

        assertEquals(Situacao.SEM_EMAIL, servico(true).reprocessarRequisicao("RA-1").situacao());
        verify(client, never()).criarRequisicao(any(), any());
    }

    @Test
    void reprocessamentoCriadoEJaExistia() {
        when(raServices.buscarDadosRequisicaoSemNotificar("RA-1")).thenReturn(ra("a@unb.br"));
        when(raServices.getGridDataSemNotificar("RA-1")).thenReturn(GRID);
        when(client.criarRequisicao(any(), any()))
                .thenReturn(new AlmoxResultado("i", "APROVADA", false, null))
                .thenReturn(new AlmoxResultado("i", "APROVADA", true, true));
        var servico = servico(true);

        assertEquals(Situacao.CRIADA, servico.reprocessarRequisicao("RA-1").situacao());
        assertEquals(Situacao.JA_EXISTIA, servico.reprocessarRequisicao("RA-1").situacao());
    }

    @Test
    void reprocessamentoJaEmProcessamentoRetornaEmProcessamento() throws Exception {
        CountDownLatch dentro = new CountDownLatch(1);
        CountDownLatch liberar = new CountDownLatch(1);
        when(raServices.buscarDadosRequisicaoSemNotificar("RA-1")).thenAnswer(inv -> {
            dentro.countDown();
            liberar.await(5, TimeUnit.SECONDS);
            return ra("a@unb.br");
        });
        when(raServices.getGridDataSemNotificar("RA-1")).thenReturn(GRID);
        when(client.criarRequisicao(any(), any())).thenReturn(new AlmoxResultado("i", "APROVADA", false, null));
        var servico = servico(true);
        Thread primeira = new Thread(() -> servico.reprocessarRequisicao("RA-1"));
        primeira.start();
        assertTrue(dentro.await(5, TimeUnit.SECONDS));

        assertEquals(Situacao.EM_PROCESSAMENTO, servico.reprocessarRequisicao("RA-1").situacao());

        liberar.countDown();
        primeira.join(5000);
    }

    @Test
    void erroDeLeituraNoReprocessamentoNaoNotificaWhatsapp() {
        when(raServices.buscarDadosRequisicaoSemNotificar("RA-1")).thenThrow(new JiraException("jira fora"));

        assertThrows(JiraException.class, () -> servico(true).reprocessarRequisicao("RA-1"));

        verifyNoInteractions(whatsapp);
        verify(raServices, never()).buscarDadosRequisicao(anyString());
    }
}
