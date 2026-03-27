package com.suxberger.ai;

import io.quarkiverse.langchain4j.auth.ModelAuthProvider;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

@ApplicationScoped
public class OllamaCloudAuthProvider implements ModelAuthProvider {

    @ConfigProperty(name = "ollama.api-key")
    String apiKey;

    @Override
    public String getAuthorization(Input input) {
        return "Bearer " + apiKey;
    }
}
