package com.skala.helpdesk.tools;

import org.springframework.stereotype.Component;

@Component
public class ToolCallTracker {

    private final ThreadLocal<Integer> callCount = ThreadLocal.withInitial(() -> 0);
    /** returnDirect 도구가 최종 응답을 만들었는지 — 출처 표기 여부가 여기에 달려 있다. */
    private final ThreadLocal<Boolean> directReturn = ThreadLocal.withInitial(() -> false);

    public void reset() {
        callCount.set(0);
        directReturn.set(false);
    }

    public void markCall(int maxCalls) {
        markCall(maxCalls, false);
    }

    public void markCall(int maxCalls, boolean returnsDirectly) {
        int next = callCount.get() + 1;
        if (next > maxCalls) {
            throw new IllegalStateException("도구 호출 한도를 초과했습니다.");
        }
        callCount.set(next);
        if (returnsDirectly) {
            directReturn.set(true);
        }
    }

    public boolean wasUsed() {
        return callCount.get() > 0;
    }

    /**
     * returnDirect 도구가 답을 만들었으면 답변의 근거는 도구 결과뿐이다.
     * 판정·계산 도구(returnDirect=false)는 모델이 RAG 근거와 함께 설명하므로 출처가 살아 있다.
     */
    public boolean usedDirectReturn() {
        return directReturn.get();
    }

    public void clear() {
        callCount.remove();
        directReturn.remove();
    }
}
