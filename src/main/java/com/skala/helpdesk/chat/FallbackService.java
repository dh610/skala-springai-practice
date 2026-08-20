package com.skala.helpdesk.chat;

import java.util.List;

import com.skala.helpdesk.web.dto.AnswerDto;
import org.springframework.stereotype.Component;

@Component
public class FallbackService {

    public AnswerDto answer(String traceId) {
        return new AnswerDto(
                "현재 AI 상담 서비스가 일시적으로 불안정합니다. 잠시 후 다시 시도해 주세요.",
                List.of(),
                false,
                traceId);
    }
}
