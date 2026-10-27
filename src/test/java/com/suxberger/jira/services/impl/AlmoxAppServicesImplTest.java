package com.suxberger.jira.services.impl;

import com.suxberger.jira.clients.AlmoxAppClient;
import com.suxberger.jira.clients.WhatsappClient;
import com.suxberger.jira.exception.AlmoxException;
import com.suxberger.jira.exception.AlmoxException.Tipo;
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
        when(raServices.buscarDadosRequisicao("RA-1")).thenReturn(ra("a@unb.br"));
        when(raServices.getGridData("RA-1")).thenReturn(GRID);
        when(client.criarRequisicao(any(), any())).thenThrow(new AlmoxException(Tipo.INDISPONIVEL, "fora"));

        assertThrows(AlmoxException.class, () -> servico(true).reprocessarRequisicao("RA-1"));
    }

    @Test
    void reprocessamentoComFlagDesligadaNaoBuscaNada() {
        servico(false).reprocessarRequisicao("RA-1");

        verifyNoInteractions(client, raServices);
    }
}
