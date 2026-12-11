package com.ai_agent.controller;

import com.ai_agent.service.agent.AgentsService;
import com.ai_agent.service.agent.AgentsService.LoopResult;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/agents")
public class AgentsController {

    private final AgentsService agentsService;

    public AgentsController(AgentsService agentsService) {
        this.agentsService = agentsService;
    }

    @PostMapping("/chat")
    public LoopResult chat(@RequestBody ChatRequest body) {
        return agentsService.talk(body.message());
    }

    public record ChatRequest(String message) {
    }
}