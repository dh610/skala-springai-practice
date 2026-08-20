package com.skala.helpdesk.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.util.List;

import com.skala.helpdesk.config.HelpDeskProperties;
import com.skala.helpdesk.tools.ToolCallTracker;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;

class MultiTurnTest {

    private final HelpDeskService service = new HelpDeskService(
            mock(ChatClient.class),
            mock(ChatMemory.class),
            mock(HelpDeskProperties.class),
            mock(ToolCallTracker.class));

    @Test
    void conversationIdSeparatesTenantUserAndSession() {
        assertThat(service.conversationId("tenant-a", "user1", "session-1"))
                .isEqualTo("tenant-a:user1:session-1")
                .isNotEqualTo(service.conversationId("tenant-a", "user2", "session-1"))
                .isNotEqualTo(service.conversationId("tenant-a", "user1", "session-2"))
                .isNotEqualTo(service.conversationId("tenant-b", "user1", "session-1"));
    }

    @Test
    void refundFollowUpUsesOrderIdFromSameConversationHistory() {
        List<Message> history = List.of(
                new UserMessage("제 주문 12345는 지금 어디예요?"),
                new AssistantMessage("주문 12345는 배송중입니다."));

        assertThat(service.forcedTool("환불로 접수해 주세요", history)).isEqualTo("createTicket");
        assertThat(service.forcedTool("환불로 접수해 주세요", List.of())).isNull();
    }
}
