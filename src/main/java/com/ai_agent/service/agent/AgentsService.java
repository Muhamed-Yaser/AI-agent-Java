
package com.ai_agent.service.agent;

import com.ai_agent.service.llm.LlmService;
import com.ai_agent.service.llm.LlmService.ModelTurn;
import com.ai_agent.service.llm.LlmService.RequestedTool;
import com.ai_agent.service.tools.StoreToolExecutor;
import com.ai_agent.service.tools.StoreTools;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AgentsService {

    private static final int MAX_STEPS = 5;

    private final LlmService llmService;
    private final StoreToolExecutor storeToolExecutor;
    private final ObjectMapper objectMapper;

    public AgentsService(
            LlmService llmService,
            StoreToolExecutor storeToolExecutor,
            ObjectMapper objectMapper
    ) {
        this.llmService = llmService;
        this.storeToolExecutor = storeToolExecutor;
        this.objectMapper = objectMapper;
    }

    public LoopResult talk(String userMessage) {

        List<Map<String, Object>> messages = new ArrayList<>();

        messages.add(Map.of(
                "role", "system",
                "content", AgentPrompt.STORE_SUPPORT_RULES
        ));

        messages.add(Map.of(
                "role", "user",
                "content", userMessage
        ));

        List<Map<String, Object>> tools = StoreTools.definitions();

        int step = 0;

        while (step < MAX_STEPS) {

            step++;

            ModelTurn turn = llmService.stepWithTools(
                    messages,
                    tools,
                    "auto"
            );

            if (turn.toolCalls() == null || turn.toolCalls().isEmpty()) {

                String reply = turn.text() != null
                        ? turn.text()
                        : "لم أتمكن من الحصول على رد.";

                return new LoopResult(reply, step);
            }

            if (turn.toolCalls().size() != 1) {
                throw new IllegalStateException(
                        "Multiple tool calls are not supported"
                );
            }

            RequestedTool call = turn.toolCalls().get(0);

            Object toolResult = runStoreTool(call);

            Map<String, Object> assistantToolMsg = new LinkedHashMap<>();

            assistantToolMsg.put("role", "assistant");
            assistantToolMsg.put("content", null);

            assistantToolMsg.put("tool_calls", List.of(
                    Map.of(
                            "id", call.callId(),
                            "type", "function",
                            "function", Map.of(
                                    "name", call.name(),
                                    "arguments", call.arguments().toString()
                            )
                    )
            ));

            messages.add(assistantToolMsg);

            messages.add(Map.of(
                    "role", "tool",
                    "tool_call_id", call.callId(),
                    "content", toJson(toolResult)
            ));
        }

        return new LoopResult(
                "Max iterations reached",
                step
        );
    }

    private Object runStoreTool(RequestedTool call) {

        JsonNode arguments = call.arguments();

        if (arguments == null || !arguments.isObject()) {
            throw new IllegalArgumentException(
                    "Tool arguments must be a JSON object"
            );
        }

        return switch (call.name()) {

            case "fetch_order" -> {
                long orderId = getRequiredId(arguments, "order_id");
                yield storeToolExecutor.readOrder(orderId);
            }

            case "fetch_customer" -> {
                long customerId = getRequiredId(arguments, "customer_id");
                yield storeToolExecutor.readCustomer(customerId);
            }

            default -> throw new IllegalArgumentException(
                    "Unknown tool: " + call.name()
            );
        };
    }

    private long getRequiredId(JsonNode arguments, String fieldName) {

        JsonNode value = arguments.get(fieldName);

        if (value == null
                || !value.isIntegralNumber()
                || !value.canConvertToLong()
                || value.asLong() <= 0) {

            throw new IllegalArgumentException(
                    "Invalid or missing argument: " + fieldName
            );
        }

        return value.asLong();
    }

    private String toJson(Object data) {

        try {
            return objectMapper.writeValueAsString(data);
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "Failed to serialize tool output",
                    ex
            );
        }
    }

    public record LoopResult(String reply, int iterations) {}
}
