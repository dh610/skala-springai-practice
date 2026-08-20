package com.skala.helpdesk.tools;

import org.springframework.ai.chat.model.ToolContext;

/**
 * 모든 도구가 공유하는 컨텍스트 접근 규칙.
 *
 * <p>사용자 ID는 절대 모델이 넘기는 파라미터에서 오지 않는다 — 모델은 ID를 지어낼 수 있다.
 * 반드시 서버가 채운 ToolContext에서만 읽는다. 이 규칙을 한 곳에 모아 도구가 늘어나도
 * 우회 경로가 생기지 않게 한다.
 */
final class ToolSupport {

    private ToolSupport() {
    }

    static String userId(ToolContext context) {
        Object userId = context == null ? null : context.getContext().get("userId");
        if (userId == null) {
            throw new IllegalStateException("ToolContext에 userId가 없습니다.");
        }
        return userId.toString();
    }

    static String traceId(ToolContext context) {
        Object traceId = context == null ? null : context.getContext().get("traceId");
        return traceId == null ? "unknown" : traceId.toString();
    }
}
