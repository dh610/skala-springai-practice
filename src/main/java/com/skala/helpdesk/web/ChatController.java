package com.skala.helpdesk.web;

import java.security.Principal;

import com.skala.helpdesk.chat.HelpDeskService;
import com.skala.helpdesk.web.dto.AnswerDto;
import com.skala.helpdesk.web.dto.AskRequest;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/chat")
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
}
