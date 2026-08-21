package com.skala.helpdesk.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import com.skala.helpdesk.config.HelpDeskProperties;
import com.skala.helpdesk.web.dto.Source;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;

class SemanticCacheTest {

    @Test
    void findsSemanticallySimilarPolicyQuestion() {
        EmbeddingModel model = mock(EmbeddingModel.class);
        when(model.embed("반품 기간은 며칠인가요?")).thenReturn(new float[] {1, 0});
        when(model.embed("마음이 바뀌면 언제까지 반품할 수 있나요?")).thenReturn(new float[] {0.99f, 0.01f});
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        SemanticCache cache = new SemanticCache(model, properties(), registry);
        cache.put("반품 기간은 며칠인가요?", "수령 후 7일 이내입니다.",
                List.of(new Source("반품교환규정.md", "2026-08-20")));

        SemanticCache.CachedAnswer hit = cache.find("마음이 바뀌면 언제까지 반품할 수 있나요?");

        assertThat(hit.answer()).contains("7일");
        assertThat(registry.counter("ai.cache.requests", "result", "hit").count()).isEqualTo(1);
    }

    @Test
    void doesNotCacheAnswerWithoutSources() {
        SemanticCache cache = new SemanticCache(
                mock(EmbeddingModel.class), properties(), new SimpleMeterRegistry());

        cache.put("모르는 질문", "확인되지 않습니다.", List.of());

        assertThat(cache.size()).isZero();
    }

    private HelpDeskProperties properties() {
        return new HelpDeskProperties(
                new HelpDeskProperties.Rag(5, 0.35),
                new HelpDeskProperties.Memory(20, 30),
                new HelpDeskProperties.Tool(5),
                new HelpDeskProperties.Input(4000),
                new HelpDeskProperties.Cache(true, 0.92, 200));
    }
}
