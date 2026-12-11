
package com.ai_agent.service.agent;

import com.ai_agent.service.llm.LlmService;
import com.ai_agent.service.llm.LlmService.ModelTurn;
import com.ai_agent.service.llm.LlmService.RequestedTool;
import com.ai_agent.service.skill.StoreSkill;
import com.ai_agent.service.skill.StoreSkillRegistry;
import com.ai_agent.service.tools.StoreToolExecutor;
import com.ai_agent.service.tools.StoreTools;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class AgentsService {

    private static final int MAX_TOOL_CALLS = 5;

    private final LlmService llmService;
    private final StoreToolExecutor storeToolExecutor;
    private final StoreSkillRegistry skillRegistry;
    private final ObjectMapper objectMapper;

    public AgentsService(
            LlmService llmService,
            StoreToolExecutor storeToolExecutor,
            StoreSkillRegistry skillRegistry,
            ObjectMapper objectMapper
    ) {
        this.llmService = llmService;
        this.storeToolExecutor = storeToolExecutor;
        this.skillRegistry = skillRegistry;
        this.objectMapper = objectMapper;
    }

    public LoopResult talk(String userMessage) {

        String selectedName = llmService.selectSkill(
                userMessage,
                skillRegistry.getDefinitions()
        );

        Optional<StoreSkill> matchedSkill =
                skillRegistry.findSkill(selectedName);

        String resolvedSkill = matchedSkill
                .map(StoreSkill::name)
                .orElse("none");

        String combinedSystemPrompt =
                buildSystemInstructions(matchedSkill);

        List<Map<String, Object>> messages = new ArrayList<>();

        messages.add(Map.of(
                "role", "system",
                "content", combinedSystemPrompt
        ));

        messages.add(Map.of(
                "role", "user",
                "content", userMessage
        ));

        List<Map<String, Object>> tools = StoreTools.definitions();

        int toolCallsExecuted = 0;
        int modelTurns = 0;

        while (true) {

            modelTurns++;

            ModelTurn turn = llmService.stepWithTools(
                    messages,
                    tools,
                    "auto"
            );

            if (turn.toolCalls() == null || turn.toolCalls().isEmpty()) {

                String reply = turn.text() != null
                        ? turn.text()
                        : "لم أتمكن من الحصول على رد.";

                return new LoopResult(
                        reply,
                        resolvedSkill,
                        modelTurns
                );
            }

            if (toolCallsExecuted >= MAX_TOOL_CALLS) {
                return new LoopResult(
                        "تم الوصول إلى الحد الأقصى لتنفيذ الأدوات.",
                        resolvedSkill,
                        modelTurns
                );
            }

            if (turn.toolCalls().size() != 1) {
                throw new IllegalStateException(
                        "Multiple tool calls are not supported"
                );
            }

            RequestedTool call = turn.toolCalls().get(0);

            Object toolResult = runStoreTool(call);

            toolCallsExecuted++;

            Map<String, Object> assistantToolMsg = new LinkedHashMap<>();

            assistantToolMsg.put("role", "assistant");
            assistantToolMsg.put("content", null);

            assistantToolMsg.put("tool_calls", List.of(
                    Map.of(
                            "id", call.callId(),
                            "type", "function",
                            "function", Map.of(
                                    "name", call.name(),
                                    "arguments", toJson(call.arguments())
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
    }

    private String buildSystemInstructions(
            Optional<StoreSkill> matchedSkill
    ) {

        if (matchedSkill.isEmpty()) {
            return AgentPrompt.STORE_SUPPORT_RULES;
        }

        StoreSkill skill = matchedSkill.get();

        String skillMarkdown =
                skillRegistry.loadInstructions(skill.name());

        if (skillMarkdown.isBlank()) {
            return AgentPrompt.STORE_SUPPORT_RULES;
        }

        return """
                %s

                Active Skill: %s
                When to use: %s

                %s
                """.formatted(
                AgentPrompt.STORE_SUPPORT_RULES,
                skill.name(),
                skill.description(),
                skillMarkdown
        );
    }

    private Object runStoreTool(RequestedTool call) {

        Map<String, Object> arguments = call.arguments();

        if (arguments == null) {
            throw new IllegalArgumentException(
                    "Tool arguments cannot be null"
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

    private long getRequiredId(
            Map<String, Object> arguments,
            String fieldName
    ) {

        Object value = arguments.get(fieldName);

        if (!(value instanceof Number number)) {
            throw new IllegalArgumentException(
                    "Missing or invalid argument: " + fieldName
            );
        }

        long id = number.longValue();

        if (id <= 0 || number.doubleValue() != id) {
            throw new IllegalArgumentException(
                    "Invalid argument: " + fieldName
            );
        }

        return id;
    }

    private String toJson(Object data) {

        try {
            return objectMapper.writeValueAsString(data);
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "Failed to serialize tool data",
                    ex
            );
        }
    }

    public record LoopResult(
            String reply,
            String skill,
            int iterations
    ) {}
}
