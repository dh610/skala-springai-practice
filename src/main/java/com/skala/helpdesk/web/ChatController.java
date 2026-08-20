package com.skala.helpdesk.web;

import java.security.Principal;
import java.time.Duration;
import java.util.List;

import com.skala.helpdesk.chat.HelpDeskService;
import com.skala.helpdesk.web.dto.AnswerDto;
import com.skala.helpdesk.web.dto.AskRequest;
import com.skala.helpdesk.web.dto.ChatMessageDto;
import com.skala.helpdesk.web.dto.StreamEvent;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/api/chat")
@Validated
public class ChatController {

    private final HelpDeskService helpDeskService;

    public ChatController(HelpDeskService helpDeskService) {
        this.helpDeskService = helpDeskService;
    }

    @PostMapping
    @Operation(summary = "HelpDesk AI 질문", description = "RAG 답변과 실제 검색에 사용된 규정 문서 출처를 반환합니다.")
    public AnswerDto ask(@Valid @RequestBody AskRequest request, Principal principal) {
        return helpDeskService.ask(principal.getName(), request.question(), request.sessionId());
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "HelpDesk AI 스트리밍 질문", description = "token 이벤트 뒤 마지막 sources 이벤트로 출처와 실행 정보를 반환합니다.")
    public Flux<ServerSentEvent<Object>> stream(@Valid @RequestBody AskRequest request, Principal principal) {
        return helpDeskService.stream(principal.getName(), request.question(), request.sessionId())
                .map(this::toServerSentEvent)
                .timeout(Duration.ofSeconds(60));
    }

    @GetMapping("/history")
    @Operation(summary = "세션 대화 이력", description = "현재 인증 사용자의 지정 세션에 저장된 최근 대화를 반환합니다.")
    public List<ChatMessageDto> history(
            @RequestParam
            @NotBlank(message = "sessionId는 필수입니다.")
            @Size(max = 100, message = "sessionId는 100자 이하여야 합니다.") String sessionId,
            Principal principal) {
        return helpDeskService.history(principal.getName(), sessionId);
    }

    @DeleteMapping("/history")
    @Operation(summary = "세션 대화 이력 삭제", description = "현재 인증 사용자의 지정 세션 이력만 삭제합니다.")
    public void clearHistory(
            @RequestParam
            @NotBlank(message = "sessionId는 필수입니다.")
            @Size(max = 100, message = "sessionId는 100자 이하여야 합니다.") String sessionId,
            Principal principal) {
        helpDeskService.clearHistory(principal.getName(), sessionId);
    }

    private ServerSentEvent<Object> toServerSentEvent(StreamEvent event) {
        return ServerSentEvent.builder(event.data()).event(event.event()).build();
    }
}
