package com.suxberger.jira.clients;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suxberger.jira.exception.AlmoxException;
import com.suxberger.jira.exception.AlmoxException.Tipo;
import com.suxberger.jira.projection.AlmoxResultado;
import com.suxberger.jira.projection.GridDataProjection;
import com.suxberger.jira.projection.RequisicaoProjection;
import com.suxberger.jira.util.GridUtil;
import com.suxberger.jira.util.SipacUtil;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Cliente do Trakis (almoxarifado): cria a requisição já aprovada, uma por RA. */
@ApplicationScoped
public class AlmoxAppClient {

    private static final int MAX_CASAS_DECIMAIS = 3;

    private static final int MAX_CORPO_NO_LOG = 200;

    private final Optional<String> almoxUrl;
    private final Optional<String> almoxToken;
    private final Duration timeout;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper = new ObjectMapper()
            .enable(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN);

    public AlmoxAppClient(@ConfigProperty(name = "almox.url") Optional<String> almoxUrl,
                          @ConfigProperty(name = "almox.token") Optional<String> almoxToken,
                          @ConfigProperty(name = "almox.timeout-seconds", defaultValue = "5") long timeoutSegundos) {
        this.almoxUrl = almoxUrl;
        this.almoxToken = almoxToken;
        this.timeout = Duration.ofSeconds(timeoutSegundos);
        // HTTP/1.1 fixo: o padrão do Java (HTTP_2) manda "Upgrade: h2c" em http://,
        // e o servidor do Next.js (Trakis) fecha a conexão sem responder (IOException).
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(timeout)
                .build();
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record RequisicaoPayload(String numeroOs, String sipac, boolean autoApprove, String externalRef,
                             Map<String, String> requester, List<ItemPayload> items) {
    }

    record ItemPayload(String externalProductId, BigDecimal quantity) {
    }

    public AlmoxResultado criarRequisicao(RequisicaoProjection requisicao, GridDataProjection gridData) {
        String url = valorObrigatorio(almoxUrl, "almox.url");
        String token = valorObrigatorio(almoxToken, "almox.token");

        String corpo = serializar(montarPayload(requisicao, gridData));
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url.replaceAll("/+$", "") + "/requests"))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .timeout(timeout)
                .POST(HttpRequest.BodyPublishers.ofString(corpo))
                .build();

        HttpResponse<String> response = enviar(request);
        return interpretar(response, requisicao.chave());
    }

    private HttpResponse<String> enviar(HttpRequest request) {
        try {
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AlmoxException(Tipo.INDISPONIVEL, "Requisição ao Trakis interrompida", e);
        } catch (IOException e) {
            // Sem a causa: a mensagem do IOException pode conter host/URL.
            throw new AlmoxException(Tipo.INDISPONIVEL,
                    "Falha de comunicação com o Trakis (" + e.getClass().getSimpleName() + ")");
        }
    }

    private AlmoxResultado interpretar(HttpResponse<String> response, String raChave) {
        int status = response.statusCode();
        if (status == 200 || status == 201) {
            AlmoxResultado resultado = lerResultado(response.body(), status == 200);
            Log.info("Trakis respondeu " + status + " para a RA " + raChave + " (id=" + resultado.id()
                    + ", status=" + resultado.status() + ", duplicada=" + resultado.duplicada() + ")");
            return resultado;
        }
        throw erroDaResposta(status, response.body());
    }

    private AlmoxResultado lerResultado(String body, boolean duplicadaPeloStatus) {
        try {
            JsonNode json = objectMapper.readTree(body);
            if (json == null || !json.isObject()) {
                return resultadoSemCorpo(body, duplicadaPeloStatus);
            }
            boolean duplicada = duplicadaPeloStatus || json.path("duplicate").asBoolean(false);
            Boolean itensConferem = json.hasNonNull("itemsMatch") ? json.get("itemsMatch").asBoolean() : null;
            return new AlmoxResultado(json.path("id").asText(null), json.path("status").asText(null),
                    duplicada, itensConferem);
        } catch (JsonProcessingException e) {
            return resultadoSemCorpo(body, duplicadaPeloStatus);
        }
    }

    // O Trakis aceitou (2xx); um corpo ilegível não deve virar erro nem provocar nova tentativa.
    private AlmoxResultado resultadoSemCorpo(String body, boolean duplicada) {
        Log.warn("Trakis respondeu 2xx com corpo que não é um JSON de objeto; tratando como sucesso. Corpo: "
                + truncar(body));
        return new AlmoxResultado(null, null, duplicada, null);
    }

    private AlmoxException erroDaResposta(int status, String body) {
        String codigo = lerCampo(body, "code");
        String mensagem = "Trakis respondeu " + status + (codigo.isEmpty() ? "" : " (" + codigo + ")")
                + ": " + truncar(lerCampo(body, "error"));
        Tipo tipo = switch (status) {
            case 422 -> tipoDoCodigo422(codigo);
            case 409 -> "insufficient_stock".equals(codigo) ? Tipo.ESTOQUE_INSUFICIENTE : Tipo.RESPOSTA_INESPERADA;
            case 401, 403 -> Tipo.NAO_AUTORIZADO;
            case 429 -> Tipo.LIMITE_REQUISICOES;
            default -> status >= 500 ? Tipo.INDISPONIVEL : Tipo.RESPOSTA_INESPERADA;
        };
        return new AlmoxException(tipo, mensagem);
    }

    private Tipo tipoDoCodigo422(String codigo) {
        return switch (codigo) {
            case "requester_not_found" -> Tipo.SOLICITANTE_NAO_ENCONTRADO;
            case "product_not_found" -> Tipo.PRODUTO_NAO_ENCONTRADO;
            default -> Tipo.PAYLOAD_INVALIDO;
        };
    }

    private String truncar(String texto) {
        if (texto == null) {
            return "";
        }
        return texto.length() <= MAX_CORPO_NO_LOG ? texto : texto.substring(0, MAX_CORPO_NO_LOG) + "...";
    }

    private String lerCampo(String body, String campo) {
        try {
            return objectMapper.readTree(body).path(campo).asText("");
        } catch (IOException | RuntimeException e) {
            return campo.equals("error") ? truncar(body) : "";
        }
    }

    private RequisicaoPayload montarPayload(RequisicaoProjection requisicao, GridDataProjection gridData) {
        return new RequisicaoPayload(
                requisicao.osChave(),
                sipacOuNull(requisicao.sipac()),
                true,
                requisicao.chave(),
                Map.of("email", requisicao.requesterEmail()),
                montarItens(gridData));
    }

    private String sipacOuNull(String sipac) {
        return SipacUtil.semSipac(sipac) ? null : sipac.trim();
    }

    /** Uma linha do grid = um item. O grid já chega com repetidos somados (GridUtil). */
    private List<ItemPayload> montarItens(GridDataProjection gridData) {
        List<ItemPayload> itens = gridData.rows().stream()
                .map(row -> new ItemPayload(produtoId(row.columns()), quantidade(row.columns())))
                .toList();
        if (itens.isEmpty()) {
            throw new AlmoxException(Tipo.PAYLOAD_INVALIDO, "Grid de materiais sem itens");
        }
        return itens;
    }

    private String produtoId(GridDataProjection.RowsProjection.ColumnsProjection colunas) {
        String id = GridUtil.produtoId(colunas);
        if (id == null) {
            throw new AlmoxException(Tipo.PAYLOAD_INVALIDO, "Linha do grid sem ID de produto");
        }
        return id;
    }

    // Regra de quantidade compartilhada (GridUtil); aqui só a validação específica do Trakis.
    private BigDecimal quantidade(GridDataProjection.RowsProjection.ColumnsProjection colunas) {
        BigDecimal quantidade = GridUtil.quantidadeEfetiva(colunas).orElseThrow(() -> new AlmoxException(
                Tipo.PAYLOAD_INVALIDO, "Quantidade ausente, inválida ou <= 0 para o produto " + GridUtil.produtoId(colunas)));
        BigDecimal normalizada = quantidade.stripTrailingZeros();
        if (normalizada.scale() > MAX_CASAS_DECIMAIS) {
            throw new AlmoxException(Tipo.PAYLOAD_INVALIDO, "Quantidade com mais de " + MAX_CASAS_DECIMAIS
                    + " casas decimais para o produto " + GridUtil.produtoId(colunas));
        }
        return normalizada;
    }

    private String serializar(RequisicaoPayload payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new AlmoxException(Tipo.PAYLOAD_INVALIDO, "Falha ao serializar a requisição para o Trakis", e);
        }
    }

    private String valorObrigatorio(Optional<String> valor, String propriedade) {
        return valor.filter(v -> !v.isBlank()).orElseThrow(() ->
                new AlmoxException(Tipo.CONFIGURACAO_AUSENTE, "Propriedade " + propriedade + " não configurada"));
    }
}
