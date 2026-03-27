package com.suxberger.jira.clients;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    /**
     * Resultado do login contendo sessionName e userId.
     */
    private record LoginResult(String sessionName, String userId) {}

    /**
     * Realiza o fluxo de autenticação (challenge + login) e retorna sessionName e userId.
     */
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
            Log.info("Vtiger login response: " + response.body());
            JsonNode json = objectMapper.readTree(response.body());
            if (json.get("success").asBoolean()) {
                String sessionName = json.get("result").get("sessionName").asText();
                String userId = json.get("result").get("userId").asText();
                return new LoginResult(sessionName, userId);
            }
            throw new RuntimeException("Falha no login do Vtiger: " + response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Requisição interrompida", e);
        } catch (IOException e) {
            throw new RuntimeException("Falha de comunicação com o Vtiger", e);
        }
    }

    /**
     * Obtém o token de challenge para autenticação.
     */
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
            throw new RuntimeException("Falha ao obter challenge do Vtiger: " + response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Requisição interrompida", e);
        } catch (IOException e) {
            throw new RuntimeException("Falha de comunicação com o Vtiger", e);
        }
    }

    /**
     * Cria uma cotação (Quote) no Vtiger com os itens do grid da requisição aprovada.
     */
    public String criarCotacao(String subject, String raChave, GridDataProjection gridData) {
        LoginResult loginResult = login();

        Map<String, Object> quoteData = new LinkedHashMap<>();
        quoteData.put("subject", subject);
        quoteData.put("quotestage", "Created");
        quoteData.put("description", raChave);
        quoteData.put("assigned_user_id", loginResult.userId());
        quoteData.put("account_id", accountId);
        quoteData.put("bill_street", "-");
        quoteData.put("ship_street", "-");
        quoteData.put("hdnTaxType", "individual");

        List<Map<String, Object>> lineItems = new ArrayList<>();
        int sequencia = 1;
        for (GridDataProjection.RowsProjection row : gridData.rows()) {
            String prodId = row.columns().id_vtiger() != null
                    ? row.columns().id_vtiger()
                    : row.columns().desc().productid();
            Log.info("Grid row - desc: " + row.columns().desc().label()
                    + " | qtde: " + row.columns().qtde()
                    + " | id_vtiger: " + row.columns().id_vtiger()
                    + " | desc.productid: " + row.columns().desc().productid());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("productid", "14x" + prodId);
            item.put("quantity", row.columns().qtde());
            item.put("listprice", 0);
            item.put("comment", row.columns().desc().label());
            item.put("sequence_no", sequencia++);
            lineItems.add(item);
        }

        // Vtiger 7.1 espera productid no nível top como primeiro item + LineItems para múltiplos
        if (!lineItems.isEmpty()) {
            quoteData.put("productid", lineItems.get(0).get("productid"));
            quoteData.put("quantity", lineItems.get(0).get("quantity"));
            quoteData.put("listprice", lineItems.get(0).get("listprice"));
            quoteData.put("comment", lineItems.get(0).get("comment"));
        }
        quoteData.put("LineItems", lineItems);

        try {
            String elementJson = objectMapper.writeValueAsString(quoteData);
            Log.info("Vtiger Quote payload: " + elementJson);

            String body = "operation=create&sessionName=" + encode(loginResult.sessionName())
                    + "&elementType=Quotes&element=" + encode(elementJson);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(getWebserviceUrl()))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            Log.info("Vtiger create quote response: " + response.body());

            JsonNode json = objectMapper.readTree(response.body());
            if (json.get("success").asBoolean()) {
                return response.body();
            }
            throw new RuntimeException("Falha ao criar cotação no Vtiger: " + response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Requisição interrompida", e);
        } catch (IOException e) {
            throw new RuntimeException("Falha de comunicação com o Vtiger", e);
        }
    }

    /**
     * Busca um registro no Vtiger pelo WebService ID (ex: "14x43258").
     */
    public String retrieve(String webserviceId) {
        LoginResult loginResult = login();

        String url = getWebserviceUrl()
                + "?operation=retrieve&sessionName=" + encode(loginResult.sessionName())
                + "&id=" + encode(webserviceId);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            Log.info("Vtiger retrieve response: " + response.body());
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Requisição interrompida", e);
        } catch (IOException e) {
            throw new RuntimeException("Falha de comunicação com o Vtiger", e);
        }
    }

    /**
     * Lista os módulos disponíveis e seus prefixos de WebService ID.
     */
    public String listTypes() {
        LoginResult loginResult = login();

        String url = getWebserviceUrl()
                + "?operation=listtypes&sessionName=" + encode(loginResult.sessionName());

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            Log.info("Vtiger listtypes response: " + response.body());
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Requisição interrompida", e);
        } catch (IOException e) {
            throw new RuntimeException("Falha de comunicação com o Vtiger", e);
        }
    }

    /**
     * Executa uma query no Vtiger (somente leitura).
     */
    public String query(String query) {
        LoginResult loginResult = login();

        String url = getWebserviceUrl()
                + "?operation=query&sessionName=" + encode(loginResult.sessionName())
                + "&query=" + encode(query);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Requisição interrompida", e);
        } catch (IOException e) {
            throw new RuntimeException("Falha de comunicação com o Vtiger", e);
        }
    }

    /**
     * Descreve os campos de um módulo no Vtiger.
     */
    public String describe(String elementType) {
        LoginResult loginResult = login();

        String url = getWebserviceUrl()
                + "?operation=describe&sessionName=" + encode(loginResult.sessionName())
                + "&elementType=" + encode(elementType);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            Log.info("Vtiger describe response: " + response.body());
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Requisição interrompida", e);
        } catch (IOException e) {
            throw new RuntimeException("Falha de comunicação com o Vtiger", e);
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
            throw new RuntimeException("MD5 não disponível", e);
        }
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
