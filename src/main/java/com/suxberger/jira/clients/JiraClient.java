package com.suxberger.jira.clients;


import com.suxberger.jira.projection.ApprovalStatusProjection;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;


@ApplicationScoped
public class JiraClient {

    @ConfigProperty(name = "jira.instance")
    String instance;

    @ConfigProperty(name = "jira.email")
    String email;

    @ConfigProperty(name = "jira.token")
    String apiToken;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    public String getOs(String chave) {
        String baseUrl = "https://" + instance + ".atlassian.net/rest/api/3";
        String url = baseUrl + "/issue/" + chave;
        String basicAuth = Base64.getEncoder()
                .encodeToString((email + ":" + apiToken).getBytes(StandardCharsets.UTF_8));

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Authorization", "Basic " + basicAuth)
                .header("Accept", "application/json")
                .GET()
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return response.body();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Requisicao interrompida", e);
        } catch (IOException e) {
            throw new RuntimeException("Falha de comunicacao com o Jira", e);
        }
        return "Erro ao obter a OS";
    }

    public String getApprovalStatus(String chave) {
        String baseUrl = "https://" + instance + ".atlassian.net/rest/";
        String url = baseUrl + "/servicedeskapi/request/" + chave + "/approval";
        String basicAuth = Base64.getEncoder()
                .encodeToString((email + ":" + apiToken).getBytes(StandardCharsets.UTF_8));

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Authorization", "Basic " + basicAuth)
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .GET()
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return response.body();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Requisicao interrompida", e);
        } catch (IOException e) {
            throw new RuntimeException("Falha de comunicacao com o Jira", e);
        }
        return "Erro ao obter o status de aprovação";
    }

    public String approveRequest(String raChave, String approvalId) {
        String baseUrl = "https://" + instance + ".atlassian.net/rest/";
        String url = baseUrl + "/servicedeskapi/request/" + raChave + "/approval/" + approvalId;
        String basicAuth = Base64.getEncoder()
                .encodeToString((email + ":" + apiToken).getBytes(StandardCharsets.UTF_8));

        String requestBody = String.format( "{ \"decision\": \"approve\" }", approvalId);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Authorization", "Basic " + basicAuth)
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return response.body();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Requisicao interrompida", e);
        } catch (IOException e) {
            throw new RuntimeException("Falha de comunicacao com o Jira", e);
        }

        return "Erro ao aprovar a solicitação";
    }

}
