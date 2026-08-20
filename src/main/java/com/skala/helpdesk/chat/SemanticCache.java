package com.skala.helpdesk.chat;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.skala.helpdesk.config.HelpDeskProperties;
import com.skala.helpdesk.web.dto.Source;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Component;

@Component
public class SemanticCache {

    private final EmbeddingModel embeddingModel;
    private final HelpDeskProperties properties;
    private final MeterRegistry registry;
    private final CopyOnWriteArrayList<Entry> entries = new CopyOnWriteArrayList<>();

    public SemanticCache(EmbeddingModel embeddingModel, HelpDeskProperties properties, MeterRegistry registry) {
        this.embeddingModel = embeddingModel;
        this.properties = properties;
        this.registry = registry;
    }

    public CachedAnswer find(String question) {
        if (!properties.cache().enabled()) {
            return null;
        }
        String normalized = normalize(question);
        for (Entry entry : entries) {
            if (entry.normalizedQuestion().equals(normalized)) {
                record("hit");
                return entry.answer();
            }
        }
        try {
            float[] embedding = embeddingModel.embed(question);
            Entry best = null;
            double bestScore = -1;
            for (Entry entry : entries) {
                double score = cosine(embedding, entry.embedding());
                if (score > bestScore) {
                    best = entry;
                    bestScore = score;
                }
            }
            if (best != null && bestScore >= properties.cache().threshold()) {
                record("hit");
                return best.answer();
            }
        } catch (RuntimeException ignored) {
            record("error");
            return null;
        }
        record("miss");
        return null;
    }

    public void put(String question, String answer, List<Source> sources) {
        if (!properties.cache().enabled() || sources.isEmpty()) {
            return;
        }
        String normalized = normalize(question);
        if (entries.stream().anyMatch(entry -> entry.normalizedQuestion().equals(normalized))) {
            return;
        }
        try {
            if (entries.size() >= properties.cache().maxEntries()) {
                entries.removeFirst();
            }
            entries.add(new Entry(normalized, embeddingModel.embed(question), new CachedAnswer(answer, sources)));
        } catch (RuntimeException ignored) {
            record("error");
        }
    }

    public int size() {
        return entries.size();
    }

    private void record(String result) {
        registry.counter("ai.cache.requests", "result", result).increment();
    }

    private String normalize(String value) {
        return value.replaceAll("[?!.\\s]", "").toLowerCase();
    }

    private double cosine(float[] left, float[] right) {
        double dot = 0;
        double leftNorm = 0;
        double rightNorm = 0;
        for (int i = 0; i < left.length; i++) {
            dot += left[i] * right[i];
            leftNorm += left[i] * left[i];
            rightNorm += right[i] * right[i];
        }
        return dot / (Math.sqrt(leftNorm) * Math.sqrt(rightNorm));
    }

    private record Entry(String normalizedQuestion, float[] embedding, CachedAnswer answer) {
    }

    public record CachedAnswer(String answer, List<Source> sources) {
    }
}
