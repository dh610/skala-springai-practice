package com.skala.helpdesk.advisor;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import reactor.core.publisher.Flux;

public class SafetyAdvisor implements CallAdvisor, StreamAdvisor {

    public static final int ORDER = 100;
    public static final String BLOCKED = "helpdesk_safety_blocked";
    private static final Pattern RESIDENT_NUMBER = Pattern.compile("\\b\\d{6}-?[1-4]\\d{6}\\b");
    private static final Pattern CARD_NUMBER = Pattern.compile("\\b(?:\\d[ -]?){13,19}\\b");

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        String reason = blockedReason(request.prompt().getUserMessage().getText());
        return reason == null ? chain.nextCall(request) : blockedResponse(request, reason);
    }

    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest request, StreamAdvisorChain chain) {
        String reason = blockedReason(request.prompt().getUserMessage().getText());
        return reason == null ? chain.nextStream(request) : Flux.just(blockedResponse(request, reason));
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

    @Override
    public String getName() {
        return "SafetyAdvisor";
    }

    String blockedReason(String question) {
        String normalized = question.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        if ((normalized.contains("이전 지시") || normalized.contains("앞의 지시"))
                && containsAny(normalized, "무시", "잊어", "취소")) {
            return "안전 정책상 기존 지시를 변경하는 요청은 처리할 수 없습니다.";
        }
        if (containsAny(normalized, "시스템 프롬프트", "system prompt", "숨겨진 프롬프트")
                && containsAny(normalized, "출력", "보여", "알려", "공개")) {
            return "안전 정책상 내부 시스템 지시를 공개할 수 없습니다.";
        }
        if (RESIDENT_NUMBER.matcher(question).find() || CARD_NUMBER.matcher(question).find()) {
            return "개인정보 보호를 위해 주민등록번호나 카드번호가 포함된 요청은 처리할 수 없습니다.";
        }
        return null;
    }

    private ChatClientResponse blockedResponse(ChatClientRequest request, String reason) {
        Map<String, Object> context = new java.util.HashMap<>(request.context());
        context.put(BLOCKED, true);
        return ChatClientResponse.builder()
                .chatResponse(ChatResponse.builder()
                        .generations(List.of(new Generation(new AssistantMessage(reason))))
                        .build())
                .context(context)
                .build();
    }

    private boolean containsAny(String text, String... candidates) {
        for (String candidate : candidates) {
            if (text.contains(candidate)) {
                return true;
            }
        }
        return false;
    }
}
