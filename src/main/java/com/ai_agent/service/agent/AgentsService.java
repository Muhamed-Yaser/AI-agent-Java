
package com.ai_agent.service.agent;

import com.ai_agent.service.llm.LlmService;
import com.ai_agent.service.llm.LlmService.ModelTurn;
import com.ai_agent.service.llm.LlmService.RequestedTool;
import com.ai_agent.service.memory.MemoryService;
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
    private final MemoryService memoryService;
    private final ObjectMapper objectMapper;

    public AgentsService(
            LlmService llmService,
            StoreToolExecutor storeToolExecutor,
            StoreSkillRegistry skillRegistry,
            MemoryService memoryService,
            ObjectMapper objectMapper
    ) {
        this.llmService = llmService;
        this.storeToolExecutor = storeToolExecutor;
        this.skillRegistry = skillRegistry;
        this.memoryService = memoryService;
        this.objectMapper = objectMapper;
    }

    public LoopResult talk(String userMessage, String sessionId) {

        String activeSessionId =
                (sessionId == null || sessionId.isBlank())
                        ? "default-session"
                        : sessionId.trim();

        // Select skill once before entering the agent loop.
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

        // Load previous conversation context.
        List<Map<String, Object>> recentHistory =
                memoryService.loadRecentContext(activeSessionId);

        Map<String, Object> incomingUserMsg = Map.of(
                "role", "user",
                "content", userMessage
        );

        List<Map<String, Object>> messages = new ArrayList<>();

        messages.add(Map.of(
                "role", "system",
                "content", combinedSystemPrompt
        ));

        messages.addAll(recentHistory);
        messages.add(incomingUserMsg);

        // Store only messages created during this request.
        List<Map<String, Object>> newMessages = new ArrayList<>();
        newMessages.add(incomingUserMsg);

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

                String finalReply = turn.text() != null
                        ? turn.text()
                        : "";

                saveFinalReply(
                        activeSessionId,
                        finalReply,
                        newMessages
                );

                return new LoopResult(
                        finalReply,
                        activeSessionId,
                        resolvedSkill,
                        modelTurns
                );
            }

            // Maximum number of tool executions reached.
            if (toolCallsExecuted >= MAX_TOOL_CALLS) {

                // Give the model one final turn without tools.
                modelTurns++;

                ModelTurn finalTurn = llmService.stepWithTools(
                        messages,
                        List.of(),
                        "none"
                );

                String finalReply = finalTurn.text() != null
                        ? finalTurn.text()
                        : "تم الوصول إلى الحد الأقصى لتنفيذ الأدوات.";

                saveFinalReply(
                        activeSessionId,
                        finalReply,
                        newMessages
                );

                return new LoopResult(
                        finalReply,
                        activeSessionId,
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

            // Preserve the assistant tool-call message.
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
            newMessages.add(assistantToolMsg);

            // Preserve the tool response.
            Map<String, Object> toolOutputMsg = Map.of(
                    "role", "tool",
                    "tool_call_id", call.callId(),
                    "content", toJson(toolResult)
            );

            messages.add(toolOutputMsg);
            newMessages.add(toolOutputMsg);
        }
    }

    private void saveFinalReply(
            String sessionId,
            String finalReply,
            List<Map<String, Object>> newMessages
    ) {

        Map<String, Object> assistantReplyMsg = Map.of(
                "role", "assistant",
                "content", finalReply
        );

        newMessages.add(assistantReplyMsg);

        memoryService.appendMessages(sessionId, newMessages);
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
                    "Failed to serialize message data",
                    ex
            );
        }
    }

    public record LoopResult(
            String reply,
            String sessionId,
            String skill,
            int iterations
    ) {}
}
