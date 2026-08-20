package com.skala.helpdesk.advisor;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.AdvisorChain;
import org.springframework.ai.chat.client.advisor.api.BaseAdvisor;

/**
 * 대명사형 후속 질문의 벡터 검색에만 최근 대화 맥락을 보강한다.
 * Memory Advisor 다음, RAG Advisor 전에 실행되어 원래 사용자 메시지는 메모리에 그대로 남는다.
 */
public class ContextualQueryAdvisor implements BaseAdvisor {

    public static final String RECENT_CONTEXT = "helpdesk_recent_context";

    private final int order;

    public ContextualQueryAdvisor(int order) {
        this.order = order;
    }

    @Override
    public int getOrder() {
        return order;
    }

    @Override
    public ChatClientRequest before(ChatClientRequest request, AdvisorChain chain) {
        Object recentContext = request.context().get(RECENT_CONTEXT);
        if (recentContext == null || recentContext.toString().isBlank()) {
            return request;
        }

        String contextualQuestion = "%s%n%n이전 대화 맥락:%n%s".formatted(
                request.prompt().getUserMessage().getText(), recentContext);
        return request.mutate()
                .prompt(request.prompt().augmentUserMessage(contextualQuestion))
                .build();
    }

    @Override
    public ChatClientResponse after(ChatClientResponse response, AdvisorChain chain) {
        return response;
    }
}
