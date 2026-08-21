package com.skala.helpdesk.chat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.skala.helpdesk.advisor.AuditAdvisor;
import com.skala.helpdesk.advisor.ContextualQueryAdvisor;
import com.skala.helpdesk.config.HelpDeskProperties;
import com.skala.helpdesk.tools.ToolCallTracker;
import com.skala.helpdesk.web.dto.AnswerDto;
import com.skala.helpdesk.web.dto.ChatMessageDto;
import com.skala.helpdesk.web.dto.Source;
import com.skala.helpdesk.web.dto.StreamEvent;
import com.skala.helpdesk.web.dto.StreamMetadata;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.document.Document;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;

@Service
public class HelpDeskService {

    public static final String DEFAULT_TENANT_ID = "skala";
    private static final Pattern ORDER_ID_PATTERN = Pattern.compile("\\b(\\d{5,})\\b");

    private final ChatClient chatClient;
    private final ChatMemory chatMemory;
    private final HelpDeskProperties properties;
    private final ToolCallTracker toolCallTracker;
    private final SemanticCache semanticCache;
    private final FallbackService fallbackService;

    public HelpDeskService(
            ChatClient chatClient,
            ChatMemory chatMemory,
            HelpDeskProperties properties,
            ToolCallTracker toolCallTracker,
            SemanticCache semanticCache,
            FallbackService fallbackService) {
        this.chatClient = chatClient;
        this.chatMemory = chatMemory;
        this.properties = properties;
        this.toolCallTracker = toolCallTracker;
        this.semanticCache = semanticCache;
        this.fallbackService = fallbackService;
    }

    public AnswerDto ask(String userId, String question, String sessionId) {
        validateQuestion(question);
        String traceId = UUID.randomUUID().toString();
        String conversationId = conversationId(DEFAULT_TENANT_ID, userId, sessionId);
        List<Message> history = chatMemory.get(conversationId);
        boolean cacheEligible = cacheEligible(question, history);
        if (cacheEligible) {
            SemanticCache.CachedAnswer cached = semanticCache.find(question);
            if (cached != null) {
                chatMemory.add(conversationId, new UserMessage(question));
                chatMemory.add(conversationId, new AssistantMessage(cached.answer()));
                return new AnswerDto(cached.answer(), cached.sources(), false, traceId);
            }
        }
        toolCallTracker.begin(traceId);
        try {
            ChatClientResponse response = chatClient.prompt()
                    .user(question)
                    .toolContext(Map.of("userId", userId, "traceId", traceId))
                    .advisors(advisor -> addAdvisorContext(
                            advisor, conversationId, userId, traceId, question, history))
                    .call()
                    .chatClientResponse();

            String answer = response.chatResponse().getResult().getOutput().getText();
            boolean toolUsed = toolCallTracker.wasUsed(traceId);
            // returnDirect 도구가 답을 만들었으면 근거는 도구 결과뿐이므로 출처를 붙이지 않는다.
            // 반대로 판정·계산 도구는 모델이 규정을 근거로 설명하므로 출처가 그대로 살아 있다.
            List<Source> sources =
                    toolCallTracker.usedDirectReturn(traceId) ? List.of() : extractSources(response);
            if (cacheEligible && !toolUsed) {
                semanticCache.put(question, answer, sources);
            }
            return new AnswerDto(answer, sources, toolUsed, traceId);
        } catch (RuntimeException exception) {
            AnswerDto fallback = fallbackService.answer(traceId);
            chatMemory.add(conversationId, new AssistantMessage(fallback.answer()));
            return fallback;
        } finally {
            toolCallTracker.end(traceId);
        }
    }

    boolean cacheEligible(String question, List<Message> history) {
        if (!history.isEmpty()
                || findOrderId(question) != null
                || containsAny(question, "그거", "그것", "그 경우", "그 주문", "그럼")
                || containsAny(question, "접수", "신청", "처리해", "해줘", "취소")) {
            return false;
        }
        return containsAny(question,
                "반품", "교환", "배송비", "배송 정책", "배송 기간", "출고", "회원", "등급", "혜택");
    }

    public Flux<StreamEvent> stream(String userId, String question, String sessionId) {
        validateQuestion(question);
        return Flux.defer(() -> {
            String traceId = UUID.randomUUID().toString();
            String conversationId = conversationId(DEFAULT_TENANT_ID, userId, sessionId);
            List<Message> history = chatMemory.get(conversationId);
            AtomicReference<List<Source>> sources = new AtomicReference<>(List.of());
            AtomicBoolean toolUsed = new AtomicBoolean(false);

            toolCallTracker.begin(traceId);
            var prompt = chatClient.prompt()
                    .user(question)
                    .toolContext(Map.of("userId", userId, "traceId", traceId))
                    .advisors(advisor -> addAdvisorContext(
                            advisor, conversationId, userId, traceId, question, history))
                    // 스트리밍 토큰 사용량은 마지막 프레임에만 실려 온다 — 계측을 위해 필요하다.
                    .options(OpenAiChatOptions.builder().streamUsage(true).build());

            Flux<StreamEvent> tokens = prompt.stream()
                    .chatClientResponse()
                    .doOnNext(response -> {
                        List<Source> responseSources = extractSources(response);
                        if (!responseSources.isEmpty()) {
                            sources.set(responseSources);
                        }
                        toolUsed.compareAndSet(false, toolCallTracker.wasUsed(traceId));
                    })
                    .handle((response, sink) -> {
                        if (response.chatResponse().getResult() != null) {
                            String text = response.chatResponse().getResult().getOutput().getText();
                            if (text != null && !text.isEmpty()) {
                                sink.next(new StreamEvent("token", text));
                            }
                        }
                    });

            return tokens.concatWith(Flux.defer(() -> Flux.just(new StreamEvent(
                            "sources",
                            new StreamMetadata(
                                    toolCallTracker.usedDirectReturn(traceId) ? List.of() : sources.get(),
                                    toolUsed.get(),
                                    traceId)))))
                    .doFinally(signal -> toolCallTracker.end(traceId));
        });
    }

    public List<ChatMessageDto> history(String userId, String sessionId) {
        return chatMemory.get(conversationId(DEFAULT_TENANT_ID, userId, sessionId)).stream()
                .map(message -> new ChatMessageDto(message.getMessageType().name(), message.getText()))
                .toList();
    }

    public void clearHistory(String userId, String sessionId) {
        chatMemory.clear(conversationId(DEFAULT_TENANT_ID, userId, sessionId));
    }

    private void addAdvisorContext(
            ChatClient.AdvisorSpec advisor,
            String conversationId,
            String userId,
            String traceId,
            String question,
            List<Message> history) {
        advisor.param(ChatMemory.CONVERSATION_ID, conversationId);
        advisor.param(AuditAdvisor.USER_ID, userId);
        advisor.param(AuditAdvisor.TRACE_ID, traceId);
        String recentContext = recentContext(question, history);
        if (!recentContext.isBlank()) {
            advisor.param(ContextualQueryAdvisor.RECENT_CONTEXT, recentContext);
        }
    }

    public String conversationId(String tenantId, String userId, String sessionId) {
        return "%s:%s:%s".formatted(tenantId, userId, sessionId);
    }

    private void validateQuestion(String question) {
        if (question.length() > properties.input().maxChars()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "question은 %d자 이하여야 합니다.".formatted(properties.input().maxChars()));
        }
    }

    private String findOrderId(String text) {
        Matcher matcher = ORDER_ID_PATTERN.matcher(text);
        return matcher.find() ? matcher.group(1) : null;
    }

    private String recentContext(String question, List<Message> history) {
        if (history.isEmpty() || !containsAny(question, "그거", "그것", "그 경우", "그 주문", "그럼")) {
            return "";
        }

        int fromIndex = Math.max(0, history.size() - 4);
        return history.subList(fromIndex, history.size()).stream()
                .map(message -> "%s: %s".formatted(message.getMessageType(), message.getText()))
                .reduce((left, right) -> left + System.lineSeparator() + right)
                .orElse("");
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
