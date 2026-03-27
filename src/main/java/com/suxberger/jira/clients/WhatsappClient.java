package com.suxberger.jira.clients;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.Map;

@ApplicationScoped
public class WhatsappClient {

    @ConfigProperty(name = "whatsapp.url")
    String whatsappUrl;

    @ConfigProperty(name = "whatsapp.token")
    String whatsappToken;

    @ConfigProperty(name = "whatsapp.phone")
    String whatsappPhoneNumber;

    private final ObjectMapper objectMapper = new ObjectMapper();

    public void sendMessage(String raChave, String message) {

        String refusalMessage = "\uD83D\uDD34 \uD83D\uDD34 \uD83D\uDD34\n" +
                "A solicitação de " + raChave + " foi recusada.\nMotivo: " + message;

        try {
            Map<String, String> payload = new LinkedHashMap<>();
            payload.put("phone", whatsappPhoneNumber);
            payload.put("body", refusalMessage);
            String body = objectMapper.writeValueAsString(payload);

            Log.info("WhatsApp payload: " + body);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(whatsappUrl))
                    .header("Content-Type", "application/json")
                    .header("token", whatsappToken)
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
            Log.info("WhatsApp response: " + response.statusCode() + " - " + response.body());
        } catch (Exception e) {
            throw new RuntimeException("Erro ao enviar mensagem via WhatsApp", e);
        }

    }
}
