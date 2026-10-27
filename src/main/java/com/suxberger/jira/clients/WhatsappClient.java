package com.suxberger.jira.clients;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.suxberger.jira.exception.WhatsappException;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@ApplicationScoped
public class WhatsappClient {

    @ConfigProperty(name = "whatsapp.url")
    String whatsappUrl;

    @ConfigProperty(name = "whatsapp.token")
    String whatsappToken;

    @ConfigProperty(name = "whatsapp.phone")
    List<String> whatsappPhoneNumbers;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public void sendMessage(String raChave, String message) {

        String refusalMessage = "\uD83D\uDD34 \uD83D\uDD34 \uD83D\uDD34\n" +
                "A solicitação de " + raChave + " foi recusada.\nMotivo: " + message;

        enviarParaTodos(refusalMessage);
    }

    /** Aviso operacional (a solicitação não foi recusada), ex.: falha na integração com o almoxarifado. */
    public void sendAlert(String raChave, String message) {
        enviarParaTodos("\u26A0\uFE0F \u26A0\uFE0F \u26A0\uFE0F\n" + raChave + "\n" + message);
    }

    private void enviarParaTodos(String texto) {
        List<String> falhas = new ArrayList<>();

        for (String phoneNumber : whatsappPhoneNumbers) {
            String phone = phoneNumber.trim();
            try {
                enviarPara(phone, texto);
            } catch (WhatsappException e) {
                falhas.add(phone + " (" + e.getMessage() + ")");
            }
        }

        if (!falhas.isEmpty()) {
            throw new WhatsappException("Falha ao notificar via WhatsApp: " + String.join("; ", falhas));
        }
    }

    private void enviarPara(String phone, String refusalMessage) {
        try {
            Map<String, String> payload = new LinkedHashMap<>();
            payload.put("phone", phone);
            payload.put("body", refusalMessage);
            String body = objectMapper.writeValueAsString(payload);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(whatsappUrl))
                    .header("Content-Type", "application/json")
                    .header("token", whatsappToken)
                    .timeout(Duration.ofSeconds(30))
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new WhatsappException("Erro ao enviar mensagem via WhatsApp. Status: " + response.statusCode());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new WhatsappException("Requisição ao WhatsApp interrompida", e);
        } catch (IOException e) {
            throw new WhatsappException("Falha de comunicação com o WhatsApp", e);
        }
    }
}
