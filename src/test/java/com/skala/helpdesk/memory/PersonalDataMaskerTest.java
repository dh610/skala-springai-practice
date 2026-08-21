package com.skala.helpdesk.memory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;

class PersonalDataMaskerTest {

    private final PersonalDataMasker masker = new PersonalDataMasker();

    @Test
    void masksPhoneNumbersInSeveralFormats() {
        assertThat(masker.mask("연락처는 010-1234-5678입니다")).contains("010-****-5678");
        assertThat(masker.mask("01098765432 로 보내주세요")).contains("010-****-5432");
        assertThat(masker.mask("011 234 5678")).contains("011-****-5678");
    }

    @Test
    void masksEmailButKeepsDomain() {
        assertThat(masker.mask("kim@example.com 으로 회신 바랍니다"))
                .contains("k***@example.com")
                .doesNotContain("kim@example.com");
    }

    @Test
    void leavesOrderNumbersAndAmountsAlone() {
        String text = "주문 12345 · 89,000원 · 수령일 2026-08-19";
        assertThat(masker.mask(text)).isEqualTo(text);
    }

    @Test
    void repositoryMasksOnSaveButNotOnRead() {
        var saved = new java.util.ArrayList<Message>();
        ChatMemoryRepository delegate = new ChatMemoryRepository() {
            @Override
            public List<String> findConversationIds() {
                return List.of();
            }

            @Override
            public List<Message> findByConversationId(String conversationId) {
                return saved;
            }

            @Override
            public void saveAll(String conversationId, List<Message> messages) {
                saved.clear();
                saved.addAll(messages);
            }

            @Override
            public void deleteByConversationId(String conversationId) {
                saved.clear();
            }
        };

        var repository = new MaskingChatMemoryRepository(delegate, masker);
        repository.saveAll("skala:user1:s1", List.of(new UserMessage("내 번호 010-1234-5678")));

        assertThat(saved).singleElement()
                .extracting(Message::getText)
                .asString()
                .contains("010-****-5678")
                .doesNotContain("010-1234-5678");
    }
}
