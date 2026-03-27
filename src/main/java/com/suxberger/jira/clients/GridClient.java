package com.suxberger.jira.clients;

import io.quarkus.logging.Log;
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
public class GridClient {

    @ConfigProperty(name = "jira.instance")
    String instance;

    @ConfigProperty(name = "grid.api.url")
    String gridApiUrl;

    @ConfigProperty(name = "grid.api.key")
    String gridApiKey;

    @ConfigProperty(name = "grid.id")
    String gridId;

    @ConfigProperty(name = "grid.account.id")
    String gridAccountId;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    public String getGridData(String chave) {
        String url = gridApiUrl + gridId + "/issue/" + chave;

        String username = gridAccountId + "@" + instance + ".atlassian.net";
        String basicAuth = Base64.getEncoder()
                .encodeToString((username + ":" + gridApiKey).getBytes(StandardCharsets.UTF_8));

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
            throw new RuntimeException("Falha de comunicacao com o Grid API", e);
        }

        return "Erro ao obter os dados do Grid";
    }

}
