package com.ai_agent.service.agent;

import com.ai_agent.service.llm.LlmService;
import org.springframework.stereotype.Service;

@Service
public class AgentsService {

    private final LlmService llmService;

    public AgentsService(LlmService llmService) {
        this.llmService = llmService;
    }

    public AgentReply talk(String userMessage) {
        String reply = llmService.askModel(AgentPrompt.STORE_SUPPORT_RULES, userMessage);
        return new AgentReply(reply, userMessage);
    }

    public record AgentReply(String reply, String message) {
    }
}