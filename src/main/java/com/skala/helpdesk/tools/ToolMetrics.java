package com.skala.helpdesk.tools;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class ToolMetrics {

    private final MeterRegistry registry;

    public ToolMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public void record(String toolName, boolean ok) {
        registry.counter("ai.tool.calls", "tool", toolName, "result", ok ? "ok" : "fail")
                .increment();
    }
}
