package com.skala.helpdesk.memory;

import java.util.List;

import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;

/**
 * 저장 직전에만 마스킹하는 ChatMemoryRepository 데코레이터.
 *
 * <p>Advisor 단계에서 마스킹하면 모델과 도구까지 가려진 값을 받아 실제 처리를 못 한다.
 * 저장 경계에서 가려야 원문 처리와 이력 보호를 함께 얻는다.
 */
public class MaskingChatMemoryRepository implements ChatMemoryRepository {

    private final ChatMemoryRepository delegate;
    private final PersonalDataMasker masker;

    public MaskingChatMemoryRepository(ChatMemoryRepository delegate, PersonalDataMasker masker) {
        this.delegate = delegate;
        this.masker = masker;
    }

    @Override
    public void saveAll(String conversationId, List<Message> messages) {
        delegate.saveAll(conversationId, messages.stream().map(this::maskMessage).toList());
    }

    @Override
    public List<String> findConversationIds() {
        return delegate.findConversationIds();
    }

    @Override
    public List<Message> findByConversationId(String conversationId) {
        return delegate.findByConversationId(conversationId);
    }

    @Override
    public void deleteByConversationId(String conversationId) {
        delegate.deleteByConversationId(conversationId);
    }

    private Message maskMessage(Message message) {
        String masked = masker.mask(message.getText());
        if (masked.equals(message.getText())) {
            return message;
        }
        return switch (message.getMessageType()) {
            case USER -> new UserMessage(masked);
            case ASSISTANT -> new AssistantMessage(masked);
            case SYSTEM -> new SystemMessage(masked);
            default -> message;
        };
    }
}
