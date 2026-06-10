package com.suxberger.jira.clients;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suxberger.jira.exception.VtigerException;
import com.suxberger.jira.projection.GridDataProjection;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@ApplicationScoped
public class VtigerClient {

    @ConfigProperty(name = "vtiger.url")
    String vtigerUrl;

    @ConfigProperty(name = "vtiger.username")
    String username;

    @ConfigProperty(name = "vtiger.access.key")
    String accessKey;

    @ConfigProperty(name = "vtiger.account.id")
    String accountId;

    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final ObjectMapper objectMapper = new ObjectMapper();

    private String getWebserviceUrl() {
        return vtigerUrl + "/webservice.php";
    }

    private record LoginResult(String sessionName, String userId) {}

    private LoginResult login() {
        String token = getChallenge();
        String generatedKey = md5(token + accessKey);

        String body = "operation=login&username=" + encode(username) + "&accessKey=" + encode(generatedKey);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(getWebserviceUrl()))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            JsonNode json = objectMapper.readTree(response.body());
            if (json.get("success").asBoolean()) {
                String sessionName = json.get("result").get("sessionName").asText();
                String userId = json.get("result").get("userId").asText();
                return new LoginResult(sessionName, userId);
            }
            throw new VtigerException("Falha no login do Vtiger: " + response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new VtigerException("Requisição ao Vtiger interrompida", e);
        } catch (IOException e) {
            throw new VtigerException("Falha de comunicação com o Vtiger", e);
        }
    }

    private String getChallenge() {
        String url = getWebserviceUrl() + "?operation=getchallenge&username=" + encode(username);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            JsonNode json = objectMapper.readTree(response.body());
            if (json.get("success").asBoolean()) {
                return json.get("result").get("token").asText();
            }
            throw new VtigerException("Falha ao obter challenge do Vtiger: " + response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new VtigerException("Requisição ao Vtiger interrompida", e);
        } catch (IOException e) {
            throw new VtigerException("Falha de comunicação com o Vtiger", e);
        }
    }

    public String criarCotacao(String subject, String raChave, String displayName, GridDataProjection gridData) {
        LoginResult loginResult = login();

        // Idempotência persistente: se já existe cotação para esta RA, não cria de novo.
        // Cobre redelivery fora da janela do guard em memória e reprocessamento espaçado (re-aprovação no Jira).
        String cotacaoExistente = buscarCotacaoExistente(loginResult.sessionName(), raChave);
        if (cotacaoExistente != null) {
            Log.warn("Cotação já existe para a RA " + raChave + " (" + cotacaoExistente
                    + "). Criação ignorada (idempotência).");
            return "Cotação já existe para a RA " + raChave + ": " + cotacaoExistente;
        }

        Map<String, Object> quoteData = new LinkedHashMap<>();
        quoteData.put("subject", subject);
        quoteData.put("quotestage", "Created");
        quoteData.put("description", raChave);
        quoteData.put("assigned_user_id", loginResult.userId());
        quoteData.put("account_id", accountId);
        quoteData.put("bill_street", "-");
        quoteData.put("ship_street", "-");
        quoteData.put("hdnTaxType", "individual");
        quoteData.put("currency_id", "21x1");
        quoteData.put("cf_908", displayName);

        List<Map<String, Object>> lineItems = new ArrayList<>();
        Set<String> produtosAdicionados = new HashSet<>();
        int sequencia = 1;
        for (GridDataProjection.RowsProjection row : gridData.rows()) {
            String prodId = row.columns().id_vtiger() != null
                    ? row.columns().id_vtiger()
                    : row.columns().desc().productid();

            if (!produtosAdicionados.add(prodId)) {
                Log.warn("Produto duplicado ignorado: " + prodId);
                continue;
            }

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("productid", "14x" + prodId);

            if (row.columns().qtde() == null || row.columns().qtde().equals("")) {
                Log.warn("Quantidade ausente para o produto " + prodId + ". Definindo quantidade como qtde_retirada");
                item.put("quantity", row.columns().qtde_retirada() != null ? row.columns().qtde_retirada() : 0);
            } else {
                item.put("quantity", row.columns().qtde());
            }

            item.put("listprice", 0);
            item.put("comment", row.columns().desc().label());
            item.put("sequence_no", sequencia++);
            lineItems.add(item);
        }

        if (!lineItems.isEmpty()) {
            quoteData.put("productid", lineItems.get(0).get("productid"));
            quoteData.put("quantity", lineItems.get(0).get("quantity"));
            quoteData.put("listprice", lineItems.get(0).get("listprice"));
            quoteData.put("comment", lineItems.get(0).get("comment"));
        }
        quoteData.put("LineItems", lineItems);

        Log.info(quoteData.toString());
        try {
            String elementJson = objectMapper.writeValueAsString(quoteData);

            String body = "operation=create&sessionName=" + encode(loginResult.sessionName())
                    + "&elementType=Quotes&element=" + encode(elementJson);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(getWebserviceUrl()))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            JsonNode json = objectMapper.readTree(response.body());
            if (json.get("success").asBoolean()) {
               JsonNode result = json.get("result");
               String quoteNo = result.path("quote_no").asText("?");
               String quoteId = result.path("id").asText("?");
               Log.info("Cotação criada no Vtiger para RA " + raChave + " — QUO=" + quoteNo + " id=" + quoteId);
               return "Cotação criada com sucesso. QUO=" + quoteNo + " id=" + quoteId;
            }
            throw new VtigerException("Falha ao criar cotação no Vtiger: " + response.body());
           //  throw new VtigerException("Falha ao criar cotação no Vtiger: ");

        }catch (InterruptedException e) {
           Thread.currentThread().interrupt();
           throw new VtigerException("Requisição ao Vtiger interrompida ", e);
        }

        catch (IOException e) {
            throw new VtigerException("Falha de comunicação com o Vtiger", e);
        }
    }

    /**
     * Consulta o Vtiger por uma cotação já existente para a RA (description = raChave).
     * Retorna uma descrição "QUO=... id=..." da primeira cotação encontrada, ou null se não houver.
     */
    private String buscarCotacaoExistente(String sessionName, String raChave) {
        String query = "select id, quote_no from Quotes where description='"
                + raChave.replace("'", "''") + "';";
        String url = getWebserviceUrl() + "?operation=query&sessionName="
                + encode(sessionName) + "&query=" + encode(query);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            JsonNode json = objectMapper.readTree(response.body());
            if (json.get("success").asBoolean()) {
                JsonNode result = json.get("result");
                if (result != null && result.size() > 0) {
                    JsonNode primeira = result.get(0);
                    return "QUO=" + primeira.path("quote_no").asText("?")
                            + " id=" + primeira.path("id").asText("?");
                }
                return null;
            }
            throw new VtigerException("Falha ao consultar cotações existentes no Vtiger: " + response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new VtigerException("Requisição ao Vtiger interrompida", e);
        } catch (IOException e) {
            throw new VtigerException("Falha de comunicação com o Vtiger", e);
        }
    }

    private String md5(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new VtigerException("MD5 não disponível", e);
        }
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
