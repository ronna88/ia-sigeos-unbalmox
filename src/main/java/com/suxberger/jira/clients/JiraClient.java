package com.suxberger.jira.clients;

import com.suxberger.jira.exception.JiraException;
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

        HttpRequest request = buildRequest(url, "GET", null);
        return sendRequest(request);
    }

    public String getApprovalStatus(String chave) {
        String baseUrl = "https://" + instance + ".atlassian.net/rest/";
        String url = baseUrl + "/servicedeskapi/request/" + chave + "/approval";

        HttpRequest request = buildRequest(url, "GET", null);
        return sendRequest(request);
    }

    public String approveRequest(String raChave, String approvalId) {
        String baseUrl = "https://" + instance + ".atlassian.net/rest/";
        String url = baseUrl + "/servicedeskapi/request/" + raChave + "/approval/" + approvalId;
        String requestBody = "{ \"decision\": \"approve\" }";

        HttpRequest request = buildRequest(url, "POST", requestBody);
        return sendRequest(request);
    }

    private HttpRequest buildRequest(String url, String method, String body) {
        String basicAuth = Base64.getEncoder()
                .encodeToString((email + ":" + apiToken).getBytes(StandardCharsets.UTF_8));

        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Authorization", "Basic " + basicAuth)
                .header("Accept", "application/json")
                .header("Content-Type", "application/json");

        if ("POST".equalsIgnoreCase(method)) {
            requestBuilder.POST(HttpRequest.BodyPublishers.ofString(body));
        } else if ("GET".equalsIgnoreCase(method)) {
            requestBuilder.GET();
        }
        return requestBuilder.build();
    }

    private String sendRequest(HttpRequest request) {
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return response.body();
            }
            throw new JiraException("Erro na requisição ao Jira. Status: " + response.statusCode());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new JiraException("Requisição ao Jira interrompida", e);
        } catch (IOException e) {
            throw new JiraException("Falha de comunicação com o Jira", e);
        }
    }
}
