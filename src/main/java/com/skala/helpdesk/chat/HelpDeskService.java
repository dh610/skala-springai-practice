package com.skala.helpdesk.chat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.skala.helpdesk.config.HelpDeskProperties;
import com.skala.helpdesk.tools.ToolCallTracker;
import com.skala.helpdesk.web.dto.AnswerDto;
import com.skala.helpdesk.web.dto.Source;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.document.Document;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi.ChatCompletionRequest.ToolChoiceBuilder;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class HelpDeskService {

    private final ChatClient chatClient;
    private final HelpDeskProperties properties;
    private final ToolCallTracker toolCallTracker;

    public HelpDeskService(
            ChatClient chatClient,
            HelpDeskProperties properties,
            ToolCallTracker toolCallTracker) {
        this.chatClient = chatClient;
        this.properties = properties;
        this.toolCallTracker = toolCallTracker;
    }

    public AnswerDto ask(String userId, String question, String sessionId) {
        validateQuestion(question);
        String traceId = UUID.randomUUID().toString();
        toolCallTracker.reset();
        try {
            var prompt = chatClient.prompt()
                    .user(question)
                    .toolContext(Map.of("userId", userId))
                    .advisors(advisor -> advisor.param(
                            ChatMemory.CONVERSATION_ID,
                            conversationId(userId, sessionId)));

            String forcedTool = forcedTool(question);
            if (forcedTool != null) {
                prompt = prompt.options(OpenAiChatOptions.builder()
                        .toolChoice(ToolChoiceBuilder.function(forcedTool))
                        .build());
            }

            ChatClientResponse response = prompt.call().chatClientResponse();

            String answer = response.chatResponse().getResult().getOutput().getText();
            return new AnswerDto(answer, extractSources(response), toolCallTracker.wasUsed(), traceId);
        } finally {
            toolCallTracker.clear();
        }
    }

    public String conversationId(String userId, String sessionId) {
        return "%s:%s".formatted(userId, sessionId);
    }

    private void validateQuestion(String question) {
        if (question.length() > properties.input().maxChars()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "question은 %d자 이하여야 합니다.".formatted(properties.input().maxChars()));
        }
    }

    private String forcedTool(String question) {
        boolean hasOrderId = question.matches("(?s).*\\b\\d{5,}\\b.*");
        if (!hasOrderId) {
            return null;
        }

        boolean ticketAction = containsAny(question, "접수", "신청", "처리해", "해줘")
                && containsAny(question, "교환", "환불");
        if (ticketAction) {
            return "createTicket";
        }

        boolean orderStatus = containsAny(question, "주문", "배송")
                && containsAny(question, "상태", "어디", "도착", "언제", "조회", "알려");
        return orderStatus ? "orderStatus" : null;
    }

    private boolean containsAny(String text, String... candidates) {
        for (String candidate : candidates) {
            if (text.contains(candidate)) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private List<Source> extractSources(ChatClientResponse response) {
        Object raw = response.context().get(QuestionAnswerAdvisor.RETRIEVED_DOCUMENTS);
        if (!(raw instanceof List<?> documents)) {
            return List.of();
        }

        return ((List<Document>) documents).stream()
                .map(document -> new Source(
                        metadata(document, "source"),
                        metadata(document, "version")))
                .filter(source -> !source.document().isBlank())
                .distinct()
                .toList();
    }

    private String metadata(Document document, String key) {
        return String.valueOf(document.getMetadata().getOrDefault(key, ""));
    }
}
