package com.skala.helpdesk.advisor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

class TokenMeterAdvisorTest {

    @Test
    void syncUsageAndLatencyAreRecorded() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        TokenMeterAdvisor advisor = new TokenMeterAdvisor(registry);
        CallAdvisorChain chain = mock(CallAdvisorChain.class);
        when(chain.nextCall(request())).thenReturn(response(11, 7));

        advisor.adviseCall(request(), chain);

        assertThat(registry.get("ai.tokens").tag("type", "prompt").tag("mode", "call").counter().count())
                .isEqualTo(11);
        assertThat(registry.get("ai.tokens").tag("type", "completion").tag("mode", "call").counter().count())
                .isEqualTo(7);
        assertThat(registry.get("ai.latency").tag("mode", "call").timer().count()).isEqualTo(1);
    }

    @Test
    void streamCumulativeUsageIsRecordedOnlyOnce() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        TokenMeterAdvisor advisor = new TokenMeterAdvisor(registry);
        StreamAdvisorChain chain = mock(StreamAdvisorChain.class);
        when(chain.nextStream(request())).thenReturn(Flux.just(response(0, 0), response(13, 9)));

        advisor.adviseStream(request(), chain).collectList().block();

        assertThat(registry.get("ai.tokens").tag("type", "prompt").tag("mode", "stream").counter().count())
                .isEqualTo(13);
        assertThat(registry.get("ai.tokens").tag("type", "completion").tag("mode", "stream").counter().count())
                .isEqualTo(9);
        assertThat(registry.get("ai.latency").tag("mode", "stream").timer().count()).isEqualTo(1);
    }

    private ChatClientRequest request() {
        return new ChatClientRequest(
                new Prompt("질문"),
                Map.of(AuditAdvisor.TRACE_ID, "trace-1", AuditAdvisor.USER_ID, "user1"));
    }

    private ChatClientResponse response(int promptTokens, int completionTokens) {
        ChatResponse chatResponse = new ChatResponse(
                List.of(new Generation(new AssistantMessage("답변"))),
                ChatResponseMetadata.builder()
                        .model("gpt-test")
                        .usage(new DefaultUsage(promptTokens, completionTokens))
                        .build());
        return new ChatClientResponse(chatResponse, Map.of());
    }
}
