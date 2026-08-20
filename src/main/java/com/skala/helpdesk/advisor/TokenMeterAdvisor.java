package com.skala.helpdesk.advisor;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.metadata.Usage;
import reactor.core.publisher.Flux;

public class TokenMeterAdvisor implements CallAdvisor, StreamAdvisor {

    public static final int ORDER = 900;
    private static final Logger log = LoggerFactory.getLogger(TokenMeterAdvisor.class);

    private final MeterRegistry registry;

    public TokenMeterAdvisor(MeterRegistry registry) {
        this.registry = registry;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        long startedAt = System.nanoTime();
        ChatClientResponse response = chain.nextCall(request);
        long elapsed = System.nanoTime() - startedAt;
        Usage usage = response.chatResponse().getMetadata().getUsage();
        record(request, usage, elapsed, model(response), "call");
        return response;
    }

    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest request, StreamAdvisorChain chain) {
        long startedAt = System.nanoTime();
        AtomicInteger promptTokens = new AtomicInteger();
        AtomicInteger completionTokens = new AtomicInteger();
        AtomicReference<String> model = new AtomicReference<>("unknown");

        return chain.nextStream(request)
                .doOnNext(response -> {
                    Usage usage = response.chatResponse().getMetadata().getUsage();
                    if (usage != null) {
                        promptTokens.accumulateAndGet(value(usage.getPromptTokens()), Math::max);
                        completionTokens.accumulateAndGet(value(usage.getCompletionTokens()), Math::max);
                    }
                    model.set(model(response));
                })
                .doOnComplete(() -> record(
                        request,
                        promptTokens.get(),
                        completionTokens.get(),
                        System.nanoTime() - startedAt,
                        model.get(),
                        "stream"));
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

    @Override
    public String getName() {
        return "TokenMeterAdvisor";
    }

    private void record(
            ChatClientRequest request,
            Usage usage,
            long elapsed,
            String model,
            String mode) {
        record(request,
                usage == null ? 0 : value(usage.getPromptTokens()),
                usage == null ? 0 : value(usage.getCompletionTokens()),
                elapsed,
                model,
                mode);
    }

    private void record(
            ChatClientRequest request,
            int promptTokens,
            int completionTokens,
            long elapsed,
            String model,
            String mode) {
        registry.counter("ai.tokens", "type", "prompt", "feature", "chat", "mode", mode)
                .increment(promptTokens);
        registry.counter("ai.tokens", "type", "completion", "feature", "chat", "mode", mode)
                .increment(completionTokens);
        registry.timer("ai.latency", "phase", "model", "model", model, "mode", mode)
                .record(elapsed, TimeUnit.NANOSECONDS);

        log.info("[{}] {} 응답 {}ms · 프롬프트 {} · 완성 {} 토큰 · mode={}",
                context(request, AuditAdvisor.TRACE_ID),
                context(request, AuditAdvisor.USER_ID),
                TimeUnit.NANOSECONDS.toMillis(elapsed),
                promptTokens,
                completionTokens,
                mode);
    }

    private String model(ChatClientResponse response) {
        String model = response.chatResponse().getMetadata().getModel();
        return model == null || model.isBlank() ? "unknown" : model;
    }

    private int value(Integer value) {
        return value == null ? 0 : value;
    }

    private String context(ChatClientRequest request, String key) {
        Object value = request.context().get(key);
        return value == null ? "unknown" : value.toString();
    }
}
