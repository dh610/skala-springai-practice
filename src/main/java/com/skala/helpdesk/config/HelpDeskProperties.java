package com.skala.helpdesk.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("helpdesk")
public record HelpDeskProperties(
        Rag rag,
        Memory memory,
        Tool tool,
        Input input,
        Cache cache) {

    public record Rag(int topK, double threshold) {
    }

    public record Memory(int maxMessages, int retentionDays) {
    }

    public record Tool(int maxCalls) {
    }

    public record Input(int maxChars) {
    }

    public record Cache(boolean enabled, double threshold, int maxEntries) {
    }
}
