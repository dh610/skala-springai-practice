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
import org.springframework.ai.openai.api.OpenAiApi.ChatCompletionRequest.ToolChoiceBuilder;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;

@Service
public class HelpDeskService {

    static final String DEFAULT_TENANT_ID = "skala";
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
        toolCallTracker.reset();
        try {
            var prompt = chatClient.prompt()
                    .user(question)
                    .toolContext(Map.of("userId", userId, "traceId", traceId))
                    .advisors(advisor -> addAdvisorContext(
                            advisor, conversationId, userId, traceId, question, history));

            String forcedTool = forcedTool(question, history);
            if (forcedTool != null) {
                prompt = prompt.options(forcedToolOptions(forcedTool, false));
            }

            ChatClientResponse response = prompt.call().chatClientResponse();

            String answer = response.chatResponse().getResult().getOutput().getText();
            List<Source> sources = extractSources(response);
            boolean toolUsed = toolCallTracker.wasUsed();
            if (cacheEligible && !toolUsed) {
                semanticCache.put(question, answer, sources);
            }
            return new AnswerDto(answer, sources, toolUsed, traceId);
        } catch (RuntimeException exception) {
            AnswerDto fallback = fallbackService.answer(traceId);
            chatMemory.add(conversationId, new AssistantMessage(fallback.answer()));
            return fallback;
        } finally {
            toolCallTracker.clear();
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
            String forcedTool = forcedTool(question, history);
            AtomicReference<List<Source>> sources = new AtomicReference<>(List.of());
            AtomicBoolean toolUsed = new AtomicBoolean(forcedTool != null);

            toolCallTracker.reset();
            var prompt = chatClient.prompt()
                    .user(question)
                    .toolContext(Map.of("userId", userId, "traceId", traceId))
                    .advisors(advisor -> addAdvisorContext(
                            advisor, conversationId, userId, traceId, question, history));
            prompt = prompt.options(forcedTool == null
                    ? OpenAiChatOptions.builder().streamUsage(true).build()
                    : forcedToolOptions(forcedTool, true));

            Flux<StreamEvent> tokens = prompt.stream()
                    .chatClientResponse()
                    .doOnNext(response -> {
                        List<Source> responseSources = extractSources(response);
                        if (!responseSources.isEmpty()) {
                            sources.set(responseSources);
                        }
                        toolUsed.compareAndSet(false, toolCallTracker.wasUsed());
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
                            new StreamMetadata(sources.get(), toolUsed.get(), traceId)))))
                    .doFinally(signal -> toolCallTracker.clear());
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

    private OpenAiChatOptions forcedToolOptions(String forcedTool, boolean streamUsage) {
        return OpenAiChatOptions.builder()
                .toolChoice(ToolChoiceBuilder.function(forcedTool))
                .streamUsage(streamUsage)
                .build();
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

    String forcedTool(String question, List<Message> history) {
        boolean hasOrderContext = findOrderId(question) != null || findRecentOrderId(history) != null;

        boolean ticketAction = containsAny(question, "접수", "신청", "처리해", "해줘")
                && containsAny(question, "교환", "환불");
        if (hasOrderContext && ticketAction) {
            return "createTicket";
        }

        boolean hasCurrentOrderId = findOrderId(question) != null;
        boolean orderStatus = containsAny(question, "주문", "배송")
                && containsAny(question, "상태", "어디", "도착", "언제", "조회", "알려");
        return hasCurrentOrderId && orderStatus ? "orderStatus" : null;
    }

    private String findRecentOrderId(List<Message> history) {
        for (int i = history.size() - 1; i >= 0; i--) {
            String orderId = findOrderId(history.get(i).getText());
            if (orderId != null) {
                return orderId;
            }
        }
        return null;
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
