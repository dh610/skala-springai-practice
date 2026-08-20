package com.skala.helpdesk.web;

import java.util.List;

import com.skala.helpdesk.rag.IngestService;
import com.skala.helpdesk.rag.IngestService.ChunkHit;
import com.skala.helpdesk.rag.IngestService.IngestResult;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private static final List<DocumentDefinition> DOCUMENTS = List.of(
            new DocumentDefinition("docs/반품교환규정.md", "return-exchange", "CS"),
            new DocumentDefinition("docs/배송정책.md", "delivery", "LOGISTICS"),
            new DocumentDefinition("docs/회원등급혜택.md", "membership", "CS"));

    private final IngestService ingestService;

    public AdminController(IngestService ingestService) {
        this.ingestService = ingestService;
    }

    @PostMapping("/ingest")
    @Operation(summary = "사내 규정 문서 인제스트", description = "기존 문서별 청크를 삭제한 뒤 최신 문서를 다시 적재합니다.")
    public List<IngestResult> ingest() {
        return DOCUMENTS.stream()
                .map(document -> ingestService.ingest(
                        new ClassPathResource(document.path()),
                        document.docType(),
                        document.dept()))
                .toList();
    }

    @GetMapping("/chunks")
    @Operation(summary = "규정 문서 유사도 검색", description = "검색된 청크의 출처, 버전, 점수와 미리보기를 반환합니다.")
    public List<ChunkHit> chunks(
            @RequestParam String q,
            @RequestParam(defaultValue = "5") int topK) {
        if (topK < 1 || topK > 20) {
            throw new IllegalArgumentException("topK는 1 이상 20 이하여야 합니다.");
        }
        return ingestService.search(q, topK);
    }

    private record DocumentDefinition(String path, String docType, String dept) {
    }
}
