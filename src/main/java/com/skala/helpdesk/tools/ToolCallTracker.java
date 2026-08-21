package com.skala.helpdesk.tools;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * 요청 한 건의 도구 호출 상태를 traceId로 추적한다.
 *
 * <p>ThreadLocal을 쓰면 스트리밍 경로에서 무너진다. 도구 실행·doOnNext·doFinally가 서로 다른
 * 리액터 스레드에서 돌기 때문에, 기록한 스레드와 읽는 스레드가 달라 값이 비거나 풀 스레드를
 * 통해 다른 요청의 값이 섞여 들어온다. 실제로 스트리밍에서 toolUsed가 뒤바뀌었다.
 * 요청을 식별하는 traceId를 키로 쓰면 스레드가 바뀌어도 정확하다.
 */
@Component
public class ToolCallTracker {

    private final Map<String, State> states = new ConcurrentHashMap<>();

    public void begin(String traceId) {
        states.put(traceId, new State());
    }

    public void markCall(String traceId, int maxCalls) {
        markCall(traceId, maxCalls, false);
    }

    public void markCall(String traceId, int maxCalls, boolean returnsDirectly) {
        State state = states.computeIfAbsent(traceId, key -> new State());
        synchronized (state) {
            if (state.count + 1 > maxCalls) {
                throw new IllegalStateException("도구 호출 한도를 초과했습니다.");
            }
            state.count++;
            if (returnsDirectly) {
                state.directReturn = true;
            }
        }
    }

    public boolean wasUsed(String traceId) {
        State state = states.get(traceId);
        return state != null && state.count > 0;
    }

    /**
     * returnDirect 도구가 답을 만들었으면 답변의 근거는 도구 결과뿐이다.
     * 판정·계산 도구(returnDirect=false)는 모델이 RAG 근거와 함께 설명하므로 출처가 살아 있다.
     */
    public boolean usedDirectReturn(String traceId) {
        State state = states.get(traceId);
        return state != null && state.directReturn;
    }

    public void end(String traceId) {
        states.remove(traceId);
    }

    private static final class State {
        private int count;
        private boolean directReturn;
    }
}
