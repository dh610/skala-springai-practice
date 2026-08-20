package com.skala.helpdesk.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AskRequest(
        @NotBlank(message = "question은 필수입니다.") String question,
        @NotBlank(message = "sessionId는 필수입니다.")
        @Size(max = 100, message = "sessionId는 100자 이하여야 합니다.") String sessionId) {
}
