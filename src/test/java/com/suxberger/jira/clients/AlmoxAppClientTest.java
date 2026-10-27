package com.suxberger.jira.clients;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suxberger.jira.exception.AlmoxException;
import com.suxberger.jira.exception.AlmoxException.Tipo;
import com.suxberger.jira.projection.AlmoxResultado;
import com.suxberger.jira.projection.GridDataProjection;
import com.suxberger.jira.projection.GridDataProjection.RowsProjection;
import com.suxberger.jira.projection.GridDataProjection.RowsProjection.ColumnsProjection;
import com.suxberger.jira.projection.GridDataProjection.RowsProjection.ColumnsProjection.DescProjection;
import com.suxberger.jira.projection.RequisicaoProjection;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class AlmoxAppClientTest {

    private HttpServer servidor;
    private AlmoxAppClient client;
    private final AtomicReference<String> corpoRecebido = new AtomicReference<>();
    private final AtomicReference<String> authRecebido = new AtomicReference<>();
    private final AtomicReference<String> caminhoRecebido = new AtomicReference<>();
    private volatile int statusResposta;
    private volatile String corpoResposta;
    private volatile long atrasoMs;

    @BeforeEach
    void subirServidor() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/", troca -> {
            corpoRecebido.set(new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            authRecebido.set(troca.getRequestHeaders().getFirst("Authorization"));
            caminhoRecebido.set(troca.getRequestURI().getPath());
            try {
                Thread.sleep(atrasoMs);
            } catch (InterruptedException ignorado) {
                Thread.currentThread().interrupt();
            }
            byte[] bytes = corpoResposta.getBytes(StandardCharsets.UTF_8);
            try {
                troca.getResponseHeaders().add("Content-Type", "application/json");
                troca.sendResponseHeaders(statusResposta, bytes.length);
                troca.getResponseBody().write(bytes);
            } catch (IOException ignorado) {
                // cliente desistiu (teste de timeout)
            } finally {
                troca.close();
            }
        });
        servidor.start();
        client = clientComTimeout(5);
    }

    private AlmoxAppClient clientComTimeout(long segundos) {
        return new AlmoxAppClient(Optional.of(urlBase()), Optional.of("segredo"), segundos);
    }

    private String urlBase() {
        return "http://127.0.0.1:" + servidor.getAddress().getPort() + "/api/v1";
    }

    @AfterEach
    void pararServidor() {
        servidor.stop(0);
    }

    private RequisicaoProjection ra(String sipac) {
        return new RequisicaoProjection("RA-15200", "UNB-123", sipac, "t", "d", "Maria", "rel@unb.br");
    }

    private RowsProjection linha(String produtoId, String qtde, String qtdeRetirada) {
        return new RowsProjection(new ColumnsProjection(new DescProjection("x", produtoId), qtde, qtdeRetirada,
                null, null, null));
    }

    private GridDataProjection grid(RowsProjection... linhas) {
        return new GridDataProjection(List.of(linhas));
    }

    private AlmoxException falha(GridDataProjection grid) {
        return assertThrows(AlmoxException.class, () -> client.criarRequisicao(ra("2026/123"), grid));
    }

    @Test
    void criaRequisicaoComContratoCorretoEResposta201() throws Exception {
        statusResposta = 201;
        corpoResposta = "{\"id\":\"abc\",\"status\":\"APROVADA\",\"externalRef\":\"RA-15200\",\"items\":[]}";

        AlmoxResultado r = client.criarRequisicao(ra("2026/123"),
                grid(linha("10", "2", null), linha("10", "1,5", null), linha("11", "", "4")));

        assertEquals("abc", r.id());
        assertFalse(r.duplicada());
        assertFalse(r.itensDivergentes());
        assertEquals("Bearer segredo", authRecebido.get());
        assertEquals("/api/v1/requests", caminhoRecebido.get());
        JsonNode json = new ObjectMapper().readTree(corpoRecebido.get());
        assertEquals("UNB-123", json.get("numeroOs").asText());
        assertEquals("2026/123", json.get("sipac").asText());
        assertTrue(json.get("autoApprove").asBoolean());
        assertEquals("RA-15200", json.get("externalRef").asText());
        assertEquals("rel@unb.br", json.get("requester").get("email").asText());
        assertEquals(2, json.get("items").size());
        assertEquals("10", json.get("items").get(0).get("externalProductId").asText());
        assertEquals(3.5, json.get("items").get(0).get("quantity").asDouble());
        assertEquals(4, json.get("items").get(1).get("quantity").asInt());
    }

    @Test
    void omiteSipacComMesmaRegraDaRaServices() throws Exception {
        statusResposta = 201;
        corpoResposta = "{\"id\":\"abc\"}";
        for (String semSipac : new String[]{"NAO SE APLICA", "não possui", "nao", "NÃO", "", "  "}) {
            client.criarRequisicao(ra(semSipac), grid(linha("10", "1", null)));
            assertFalse(new ObjectMapper().readTree(corpoRecebido.get()).has("sipac"), semSipac);
        }
        client.criarRequisicao(ra("EMERGENCIA"), grid(linha("10", "1", null)));
        assertEquals("EMERGENCIA", new ObjectMapper().readTree(corpoRecebido.get()).get("sipac").asText());
    }

    @Test
    void omiteSipacQuandoNao() throws Exception {
        statusResposta = 201;
        corpoResposta = "{\"id\":\"abc\",\"status\":\"APROVADA\"}";

        client.criarRequisicao(ra("NÃO"), grid(linha("10", "1", null)));

        assertFalse(new ObjectMapper().readTree(corpoRecebido.get()).has("sipac"));
    }

    @Test
    void resposta200ComItemsMatchTrueNaoEDivergente() {
        statusResposta = 200;
        corpoResposta = "{\"id\":\"abc\",\"status\":\"APROVADA\",\"duplicate\":true,\"itemsMatch\":true}";

        AlmoxResultado r = client.criarRequisicao(ra("1"), grid(linha("10", "1", null)));

        assertTrue(r.duplicada());
        assertFalse(r.itensDivergentes());
    }

    @Test
    void resposta200ComItemsMatchFalseEDivergente() {
        statusResposta = 200;
        corpoResposta = "{\"id\":\"abc\",\"status\":\"APROVADA\",\"duplicate\":true,\"itemsMatch\":false}";

        AlmoxResultado r = client.criarRequisicao(ra("1"), grid(linha("10", "1", null)));

        assertTrue(r.itensDivergentes());
    }

    @Test
    void mapeia422SolicitanteNaoEncontrado() {
        statusResposta = 422;
        corpoResposta = "{\"error\":\"sem usuario\",\"code\":\"requester_not_found\"}";

        assertEquals(Tipo.SOLICITANTE_NAO_ENCONTRADO, falha(grid(linha("10", "1", null))).getTipo());
    }

    @Test
    void mapeia422ProdutoNaoEncontradoEPayloadInvalido() {
        statusResposta = 422;
        corpoResposta = "{\"error\":\"x\",\"code\":\"product_not_found\"}";
        assertEquals(Tipo.PRODUTO_NAO_ENCONTRADO, falha(grid(linha("10", "1", null))).getTipo());

        corpoResposta = "{\"error\":\"x\",\"code\":\"invalid_payload\"}";
        assertEquals(Tipo.PAYLOAD_INVALIDO, falha(grid(linha("10", "1", null))).getTipo());
    }

    @Test
    void mapeia409EstoqueInsuficiente() {
        statusResposta = 409;
        corpoResposta = "{\"error\":\"sem estoque\",\"code\":\"insufficient_stock\"}";

        assertEquals(Tipo.ESTOQUE_INSUFICIENTE, falha(grid(linha("10", "1", null))).getTipo());
    }

    @Test
    void mapeia401_429E5xx() {
        statusResposta = 401;
        corpoResposta = "{\"error\":\"token\",\"code\":\"unauthorized\"}";
        assertEquals(Tipo.NAO_AUTORIZADO, falha(grid(linha("10", "1", null))).getTipo());

        statusResposta = 429;
        assertEquals(Tipo.LIMITE_REQUISICOES, falha(grid(linha("10", "1", null))).getTipo());

        statusResposta = 503;
        corpoResposta = "bad gateway html";
        assertEquals(Tipo.INDISPONIVEL, falha(grid(linha("10", "1", null))).getTipo());
    }

    @Test
    void timeoutViraIndisponivel() {
        client = clientComTimeout(1);
        atrasoMs = 2500;
        statusResposta = 201;
        corpoResposta = "{}";

        assertEquals(Tipo.INDISPONIVEL, falha(grid(linha("10", "1", null))).getTipo());
    }

    @Test
    void rejeitaQuantidadeInvalidaSemChamarServidor() {
        corpoResposta = "{}";
        statusResposta = 201;
        for (String qtde : new String[]{"0", "-1", "abc", "1,2345"}) {
            assertEquals(Tipo.PAYLOAD_INVALIDO, falha(grid(linha("10", qtde, null))).getTipo(), qtde);
        }
        assertNull(corpoRecebido.get());
    }

    @Test
    void configuracaoVaziaOuEmBrancoFalhaComConfiguracaoAusente() {
        GridDataProjection g = grid(linha("10", "1", null));
        var combinacoes = List.of(
                new AlmoxAppClient(Optional.empty(), Optional.of("t"), 5),
                new AlmoxAppClient(Optional.of(""), Optional.of("t"), 5),
                new AlmoxAppClient(Optional.of(" "), Optional.of("t"), 5),
                new AlmoxAppClient(Optional.of(urlBase()), Optional.empty(), 5),
                new AlmoxAppClient(Optional.of(urlBase()), Optional.of(""), 5),
                new AlmoxAppClient(Optional.of(urlBase()), Optional.of("  "), 5));
        for (AlmoxAppClient c : combinacoes) {
            var e = assertThrows(AlmoxException.class, () -> c.criarRequisicao(ra("1"), g));
            assertEquals(Tipo.CONFIGURACAO_AUSENTE, e.getTipo());
        }
        assertNull(corpoRecebido.get());
    }

    @Test
    void outro409NaoEEstoqueInsuficiente() {
        statusResposta = 409;
        corpoResposta = "{\"error\":\"conflito\",\"code\":\"outra_coisa\"}";

        assertEquals(Tipo.RESPOSTA_INESPERADA, falha(grid(linha("10", "1", null))).getTipo());
    }

    @Test
    void sucesso2xxComCorpoNaoJsonNaoEErro() {
        statusResposta = 201;
        corpoResposta = "<html>ok</html>";

        AlmoxResultado r = client.criarRequisicao(ra("1"), grid(linha("10", "1", null)));

        assertNull(r.id());
        assertFalse(r.duplicada());
    }

    @Test
    void mensagemDeErroTruncaCorpoLongoEnaoVazaUrl() {
        statusResposta = 500;
        corpoResposta = "x".repeat(5000);

        AlmoxException e = falha(grid(linha("10", "1", null)));

        assertTrue(e.getMessage().length() < 300, "mensagem longa demais: " + e.getMessage().length());
        assertFalse(e.getMessage().contains("127.0.0.1"));
    }

    @Test
    void falhaDeConexaoNaoIncluiHostNaMensagem() {
        servidor.stop(0);

        AlmoxException e = falha(grid(linha("10", "1", null)));

        assertEquals(Tipo.INDISPONIVEL, e.getTipo());
        assertFalse(e.getMessage().contains("127.0.0.1"));
        assertNull(e.getCause());
    }

    @Test
    void prefereIdVtigerEDepoisProductidESomaRepetidos() throws Exception {
        statusResposta = 201;
        corpoResposta = "{\"id\":\"a\"}";
        var comIdVtiger = new RowsProjection(new ColumnsProjection(new DescProjection("x", "TRAKIS-1"), "1", null,
                null, null, "VT-9"));
        var repetida = new RowsProjection(new ColumnsProjection(new DescProjection("x", "OUTRO"), "2", null,
                null, null, "VT-9"));

        client.criarRequisicao(ra("1"), grid(comIdVtiger, repetida, linha("55", "1", null)));

        JsonNode itens = new ObjectMapper().readTree(corpoRecebido.get()).get("items");
        assertEquals(2, itens.size());
        assertEquals("VT-9", itens.get(0).get("externalProductId").asText());
        assertEquals(3, itens.get(0).get("quantity").asInt());
        assertEquals("55", itens.get(1).get("externalProductId").asText());
    }
}
