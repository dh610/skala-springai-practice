package com.skala.helpdesk.web.dto;

import java.util.List;

public record AnswerDto(
        String answer,
        List<Source> sources,
        boolean toolUsed,
        String traceId) {
}
