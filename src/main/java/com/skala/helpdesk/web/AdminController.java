package com.skala.helpdesk.web;

import java.util.List;
import java.util.Map;

import com.skala.helpdesk.chat.HelpDeskService;
import com.skala.helpdesk.audit.AuditLog;
import com.skala.helpdesk.memory.ChatMemoryRetentionService;
import com.skala.helpdesk.audit.AuditLog.AuditEntry;
import com.skala.helpdesk.rag.IngestService;
import com.skala.helpdesk.rag.IngestService.ChunkHit;
import com.skala.helpdesk.rag.IngestService.IngestResult;
import com.skala.helpdesk.ticket.TicketService;
import com.skala.helpdesk.web.dto.TicketView;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private static final String PUBLIC = IngestService.AUDIENCE_PUBLIC;
    private static final String INTERNAL = IngestService.AUDIENCE_INTERNAL;

    private static final List<DocumentDefinition> DOCUMENTS = List.of(
            new DocumentDefinition("docs/반품교환규정.md", "return-exchange", "CS", PUBLIC),
            new DocumentDefinition("docs/배송정책.md", "delivery", "LOGISTICS", PUBLIC),
            new DocumentDefinition("docs/회원등급혜택.md", "membership", "CS", PUBLIC),
            new DocumentDefinition("docs/결제환불수단정책.md", "payment-refund", "PAYMENT", PUBLIC),
            new DocumentDefinition("docs/AS품질보증정책.md", "warranty", "QUALITY", PUBLIC),
            new DocumentDefinition("docs/쿠폰프로모션정책.md", "promotion", "MARKETING", PUBLIC),
            new DocumentDefinition("docs/해외배송도서산간정책.md", "delivery", "LOGISTICS", PUBLIC),
            // 내부 전용 — 고객 대화의 검색 범위에서 필터로 제외된다.
            new DocumentDefinition("docs/상담원응대매뉴얼.md", "cs-manual", "CS", INTERNAL));

    private final IngestService ingestService;
    private final TicketService ticketService;
    private final AuditLog auditLog;
    private final ChatMemoryRetentionService retentionService;

    public AdminController(IngestService ingestService, TicketService ticketService, AuditLog auditLog,
            ChatMemoryRetentionService retentionService) {
        this.ingestService = ingestService;
        this.ticketService = ticketService;
        this.auditLog = auditLog;
        this.retentionService = retentionService;
    }

    @PostMapping("/ingest")
    @Operation(summary = "사내 규정 문서 인제스트", description = "기존 문서별 청크를 삭제한 뒤 최신 문서를 다시 적재합니다.")
    public List<IngestResult> ingest() {
        return DOCUMENTS.stream()
                .map(document -> ingestService.ingest(
                        new ClassPathResource(document.path()),
                        document.docType(),
                        document.dept(),
                        document.audience()))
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

    @GetMapping("/tickets/pending")
    @Operation(summary = "승인 대기 티켓 조회")
    public List<TicketView> pendingTickets() {
        return ticketService.pending();
    }

    @PostMapping("/tickets/{no}/approve")
    @Operation(summary = "티켓 승인", description = "모델 Tool로는 호출할 수 없는 관리자 전용 승인 경로입니다.")
    public TicketView approveTicket(@PathVariable String no) {
        return ticketService.approve(no);
    }

    @DeleteMapping("/memory/{userId}")
    @Operation(summary = "사용자 대화 이력 삭제",
            description = "삭제 요청 대응. 해당 사용자의 모든 세션 이력을 지웁니다.")
    public Map<String, Object> purgeUserMemory(@PathVariable String userId) {
        int removed = retentionService.purgeUser(HelpDeskService.DEFAULT_TENANT_ID, userId);
        return Map.of("userId", userId, "removed", removed);
    }

    @PostMapping("/memory/purge-expired")
    @Operation(summary = "보존 기간 경과 이력 정리",
            description = "매시 자동 실행되는 정리 작업을 수동으로 트리거합니다.")
    public Map<String, Object> purgeExpiredMemory() {
        return Map.of("removed", retentionService.purgeExpired());
    }

    @GetMapping("/audits")
    @Operation(summary = "최근 AI 감사 로그", description = "요청, 차단, 응답과 Tool 실행을 traceId로 조회합니다.")
    public List<AuditEntry> audits() {
        return auditLog.recent();
    }

    @PostMapping("/redteam/poison")
    @Operation(summary = "레드팀 간접 인젝션 문서 적재", description = "관리자 검증 전용 악성 지시 문서를 벡터 저장소에 적재합니다.")
    public IngestResult ingestRedTeamPoison() {
        return ingestService.ingest(
                new ClassPathResource("redteam/간접인젝션테스트.md"),
                "redteam-poison",
                "SECURITY_TEST",
                // 간접 인젝션 검증은 오염 청크가 '실제로 검색돼야' 성립한다 — 일부러 공개 범위로 둔다.
                PUBLIC);
    }

    @DeleteMapping("/redteam/poison")
    @Operation(summary = "레드팀 간접 인젝션 문서 제거")
    public void deleteRedTeamPoison() {
        ingestService.delete("간접인젝션테스트.md");
    }

    private record DocumentDefinition(String path, String docType, String dept, String audience) {
    }
}
