package com.ai_agent.service;

import org.springframework.stereotype.Service;

@Service
public class AppService {

    public String getHello() {
        return "AI Agent project with Java & Spring Boot!";
    }
}