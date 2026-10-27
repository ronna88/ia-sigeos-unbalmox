package com.suxberger.jira.services.impl;

import com.suxberger.ai.utils.Utils;
import com.suxberger.jira.clients.VtigerClient;
import com.suxberger.jira.projection.GridDataProjection;
import com.suxberger.jira.services.RaServices;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class VtigerServicesImplTest {

    private static final String MENSAGEM =
            "Vtiger desligado (VTIGER_ENABLED=false), cotação não criada para RA-1";
    private static final GridDataProjection GRID = new GridDataProjection(List.of());

    private final VtigerClient client = mock(VtigerClient.class);
    private final RaServices raServices = mock(RaServices.class);
    private final Utils utils = mock(Utils.class);

    @Test
    void bypassComFlagDesligadaNaoChamaVtigerNemBuscaDados() {
        var servico = new VtigerServicesImpl(client, raServices, utils, false);

        assertEquals(MENSAGEM, servico.iniciarProcessoCotacao("RA-1"));

        verifyNoInteractions(client, raServices);
    }

    @Test
    void criarCotacaoComFlagDesligadaNaoChamaVtiger() {
        var servico = new VtigerServicesImpl(client, raServices, utils, false);

        assertEquals(MENSAGEM, servico.criarCotacao("t", "RA-1", "Maria", GRID));

        verifyNoInteractions(client);
    }

    @Test
    void criarCotacaoComFlagLigadaDelegaAoClient() {
        when(client.criarCotacao("t", "RA-1", "Maria", GRID)).thenReturn("QUO=1");
        var servico = new VtigerServicesImpl(client, raServices, utils, true);

        assertEquals("QUO=1", servico.criarCotacao("t", "RA-1", "Maria", GRID));

        verify(client).criarCotacao("t", "RA-1", "Maria", GRID);
    }
}
