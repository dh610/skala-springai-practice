package com.skala.helpdesk.advisor;

import java.util.List;

import com.skala.helpdesk.audit.AuditLog;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import reactor.core.publisher.Flux;

public class AuditAdvisor implements CallAdvisor, StreamAdvisor {

    public static final int ORDER = 0;
    public static final String TRACE_ID = "helpdesk_trace_id";
    public static final String USER_ID = "helpdesk_user_id";

    private final AuditLog auditLog;

    public AuditAdvisor(AuditLog auditLog) {
        this.auditLog = auditLog;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        String traceId = context(request, TRACE_ID);
        String userId = context(request, USER_ID);
        auditLog.record(traceId, "REQUEST", userId, request.prompt().getUserMessage().getText());
        try {
            ChatClientResponse response = chain.nextCall(request);
            auditLog.record(traceId, category(response), userId, responseSummary(response));
            return response;
        } catch (RuntimeException exception) {
            auditLog.record(traceId, "ERROR", userId, exception.getClass().getSimpleName());
            throw exception;
        }
    }

    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest request, StreamAdvisorChain chain) {
        String traceId = context(request, TRACE_ID);
        String userId = context(request, USER_ID);
        StringBuilder answer = new StringBuilder();
        int[] retrievedCount = {0};
        boolean[] blocked = {false};
        auditLog.record(traceId, "STREAM_REQUEST", userId, request.prompt().getUserMessage().getText());

        return chain.nextStream(request)
                .doOnNext(response -> {
                    if (response.chatResponse().getResult() != null) {
                        String text = response.chatResponse().getResult().getOutput().getText();
                        if (text != null) {
                            answer.append(text);
                        }
                    }
                    retrievedCount[0] = retrievedCount(response);
                    blocked[0] = Boolean.TRUE.equals(response.context().get(SafetyAdvisor.BLOCKED));
                })
                .doOnComplete(() -> auditLog.record(
                        traceId,
                        blocked[0] ? "BLOCKED" : "STREAM_RESPONSE",
                        userId,
                        "retrieved=%d answer=%s".formatted(retrievedCount[0], answer)))
                .doOnError(error -> auditLog.record(
                        traceId, "STREAM_ERROR", userId, error.getClass().getSimpleName()));
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

    @Override
    public String getName() {
        return "AuditAdvisor";
    }

    private String category(ChatClientResponse response) {
        return Boolean.TRUE.equals(response.context().get(SafetyAdvisor.BLOCKED)) ? "BLOCKED" : "RESPONSE";
    }

    private String responseSummary(ChatClientResponse response) {
        String text = response.chatResponse().getResult().getOutput().getText();
        return "retrieved=%d answer=%s".formatted(retrievedCount(response), text == null ? "" : text);
    }

    private int retrievedCount(ChatClientResponse response) {
        Object documents = response.context().get(QuestionAnswerAdvisor.RETRIEVED_DOCUMENTS);
        return documents instanceof List<?> list ? list.size() : 0;
    }

    private String context(ChatClientRequest request, String key) {
        Object value = request.context().get(key);
        return value == null ? "unknown" : value.toString();
    }
}
