package com.skala.helpdesk.rag;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.TextReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

@Service
public class IngestService {

    private static final Logger log = LoggerFactory.getLogger(IngestService.class);
    private static final int CHUNK_SIZE = 800;
    private static final int MIN_CHUNK_SIZE_CHARS = 350;
    private static final int PREVIEW_LENGTH = 160;

    private final VectorStore vectorStore;

    public IngestService(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    public IngestResult ingest(Resource resource, String docType, String dept) {
        String source = resource.getFilename() == null ? "unknown" : resource.getFilename();

        vectorStore.delete(new FilterExpressionBuilder().eq("source", source).build());

        TextReader reader = new TextReader(resource);
        List<Document> rawDocuments = reader.get();
        List<Document> chunks = TokenTextSplitter.builder()
                .withChunkSize(CHUNK_SIZE)
                .withMinChunkSizeChars(MIN_CHUNK_SIZE_CHARS)
                .withKeepSeparator(true)
                .build()
                .apply(rawDocuments);

        String version = LocalDate.now().toString();
        List<Document> enriched = chunks.stream()
                .map(chunk -> enrich(chunk, source, docType, dept, version))
                .toList();

        vectorStore.add(enriched);
        log.info("규정 문서 인제스트 완료 source={} chunks={} version={}", source, enriched.size(), version);
        return new IngestResult(source, enriched.size(), version);
    }

    public List<ChunkHit> search(String query, int topK) {
        SearchRequest request = SearchRequest.builder()
                .query(query)
                .topK(topK)
                .similarityThreshold(0.0)
                .build();

        return vectorStore.similaritySearch(request).stream()
                .map(document -> new ChunkHit(
                        metadata(document, "source"),
                        metadata(document, "docType"),
                        metadata(document, "dept"),
                        metadata(document, "version"),
                        document.getScore(),
                        preview(document.getText())))
                .toList();
    }

    public void delete(String source) {
        vectorStore.delete(new FilterExpressionBuilder().eq("source", source).build());
        log.info("벡터 문서 삭제 완료 source={}", source);
    }

    private Document enrich(
            Document chunk,
            String source,
            String docType,
            String dept,
            String version) {
        Map<String, Object> metadata = new HashMap<>(chunk.getMetadata());
        metadata.put("source", source);
        metadata.put("docType", docType);
        metadata.put("dept", dept);
        metadata.put("version", version);
        return new Document(chunk.getText(), metadata);
    }

    private String metadata(Document document, String key) {
        return String.valueOf(document.getMetadata().getOrDefault(key, ""));
    }

    private String preview(String text) {
        if (text == null) {
            return "";
        }
        String normalized = text.replaceAll("\\s+", " ").trim();
        return normalized.substring(0, Math.min(PREVIEW_LENGTH, normalized.length()));
    }

    public record IngestResult(String source, int chunkCount, String version) {
    }

    public record ChunkHit(
            String source,
            String docType,
            String dept,
            String version,
            Double score,
            String preview) {
    }
}
