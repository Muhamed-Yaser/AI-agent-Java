package com.ai_agent.service.llm;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class LlmService {

    private final RestClient restClient;
    private final String model;

    public LlmService(
            @Value("${groq.base-url}") String baseUrl,
            @Value("${groq.api-key}") String apiKey,
            @Value("${groq.model}") String model
    ) {
        this.model = model;
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("Authorization", "Bearer " + apiKey)
                .defaultHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    public String askModel(String userMessage) {
        return askModel(null, userMessage);
    }

    public String askModel(String systemInstructions, String userMessage) {
        List<Map<String, String>> messages = new ArrayList<>();

        if (systemInstructions != null && !systemInstructions.isBlank()) {
            messages.add(Map.of("role", "system", "content", systemInstructions));
        }
        messages.add(Map.of("role", "user", "content", userMessage));

        Map<String, Object> body = Map.of(
                "model", model,
                "messages", messages
        );

        GroqResponse response = restClient.post()
                .uri("/chat/completions")
                .body(body)
                .retrieve()
                .body(GroqResponse.class);

        if (response == null || response.choices() == null || response.choices().isEmpty()) {
            throw new IllegalStateException("Empty response from Groq");
        }

        return response.choices().get(0).message().content();
    }

    private record GroqResponse(List<Choice> choices) {}
    private record Choice(Message message) {}
    private record Message(String role, String content) {}
}