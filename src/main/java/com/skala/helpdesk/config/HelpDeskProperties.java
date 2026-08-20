package com.skala.helpdesk.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("helpdesk")
public record HelpDeskProperties(
        Rag rag,
        Memory memory,
        Tool tool,
        Input input) {

    public record Rag(int topK, double threshold) {
    }

    public record Memory(int maxMessages) {
    }

    public record Tool(int maxCalls) {
    }

    public record Input(int maxChars) {
    }
}
