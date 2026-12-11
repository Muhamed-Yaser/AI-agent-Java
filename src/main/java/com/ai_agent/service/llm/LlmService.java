
package com.ai_agent.service.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class LlmService {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String model;

    public LlmService(
            @Value("${groq.base-url}") String baseUrl,
            @Value("${groq.api-key}") String apiKey,
            @Value("${groq.model}") String model,
            ObjectMapper objectMapper
    ) {
        this.model = model;
        this.objectMapper = objectMapper;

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

        List<Map<String, Object>> messages = new ArrayList<>();

        if (systemInstructions != null && !systemInstructions.isBlank()) {
            messages.add(Map.of(
                    "role", "system",
                    "content", systemInstructions
            ));
        }

        messages.add(Map.of(
                "role", "user",
                "content", userMessage
        ));

        ModelTurn turn = stepWithTools(messages, List.of(), "none");

        return turn.text() != null ? turn.text() : "";
    }

    public ModelTurn stepWithTools(
            List<Map<String, Object>> messages,
            List<Map<String, Object>> tools,
            String toolChoice
    ) {

        Map<String, Object> body = new LinkedHashMap<>();

        body.put("model", model);
        body.put("temperature", 0.3);
        body.put("messages", messages);

        if (tools != null && !tools.isEmpty()) {
            body.put("tools", tools);
            body.put("tool_choice", toolChoice != null ? toolChoice : "auto");
            body.put("parallel_tool_calls", false);
        }

        GroqChatResponse response = restClient.post()
                .uri("/chat/completions")
                .body(body)
                .retrieve()
                .body(GroqChatResponse.class);

        if (response == null
                || response.choices() == null
                || response.choices().isEmpty()) {
            throw new IllegalStateException("Empty response from Groq");
        }

        AssistantMessage msg = response.choices().get(0).message();

        List<RequestedTool> calls = new ArrayList<>();

        if (msg.tool_calls() != null) {
            for (RawToolCall raw : msg.tool_calls()) {

                JsonNode parsedArgs = parseArguments(
                        raw.function().arguments()
                );

                calls.add(new RequestedTool(
                        raw.id(),
                        raw.function().name(),
                        parsedArgs
                ));
            }
        }

        return new ModelTurn(msg.content(), calls);
    }

    private JsonNode parseArguments(String rawJson) {

        if (rawJson == null || rawJson.isBlank()) {
            return objectMapper.createObjectNode();
        }

        try {
            return objectMapper.readTree(rawJson);
        } catch (Exception ex) {
            throw new IllegalArgumentException(
                    "Invalid tool arguments JSON",
                    ex
            );
        }
    }

    public record RequestedTool(
            String callId,
            String name,
            JsonNode arguments
    ) {}

    public record ModelTurn(
            String text,
            List<RequestedTool> toolCalls
    ) {}

    private record GroqChatResponse(
            List<Choice> choices
    ) {}

    private record Choice(
            AssistantMessage message
    ) {}

    private record AssistantMessage(
            String role,
            String content,
            List<RawToolCall> tool_calls
    ) {}

    private record RawToolCall(
            String id,
            String type,
            FunctionCall function
    ) {}

    private record FunctionCall(
            String name,
            String arguments
    ) {}
}
