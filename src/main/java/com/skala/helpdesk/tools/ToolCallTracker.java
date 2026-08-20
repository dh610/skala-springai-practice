package com.skala.helpdesk.tools;

import org.springframework.stereotype.Component;

@Component
public class ToolCallTracker {

    private final ThreadLocal<Integer> callCount = ThreadLocal.withInitial(() -> 0);

    public void reset() {
        callCount.set(0);
    }

    public void markCall(int maxCalls) {
        int next = callCount.get() + 1;
        if (next > maxCalls) {
            throw new IllegalStateException("도구 호출 한도를 초과했습니다.");
        }
        callCount.set(next);
    }

    public boolean wasUsed() {
        return callCount.get() > 0;
    }

    public void clear() {
        callCount.remove();
    }
}
