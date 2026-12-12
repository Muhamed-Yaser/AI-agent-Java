
package com.ai_agent.controller;

import com.ai_agent.service.agent.AgentsService;
import com.ai_agent.service.agent.AgentsService.LoopResult;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/agents")
public class AgentsController {

    private static final int MAX_MESSAGE_LENGTH = 10_000;
    private static final int MAX_SESSION_ID_LENGTH = 120;

    private final AgentsService agentsService;

    public AgentsController(AgentsService agentsService) {
        this.agentsService = agentsService;
    }

    @PostMapping("/chat")
    public LoopResult chat(@RequestBody ChatRequest body) {

        if (body == null
                || body.message() == null
                || body.message().isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Message must be a non-empty string"
            );
        }

        if (body.message().length() > MAX_MESSAGE_LENGTH) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Message exceeds maximum allowed length"
            );
        }

        if (body.sessionId() != null
                && body.sessionId().length() > MAX_SESSION_ID_LENGTH) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Session ID exceeds maximum allowed length"
            );
        }

        return agentsService.talk(
                body.message().trim(),
                body.sessionId()
        );
    }

    public record ChatRequest(
            String message,
            String sessionId
    ) {}
}
