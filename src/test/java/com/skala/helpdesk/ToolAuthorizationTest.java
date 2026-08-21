package com.skala.helpdesk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

import com.skala.helpdesk.audit.AuditLog;
import com.skala.helpdesk.config.HelpDeskProperties;
import com.skala.helpdesk.repository.OrderRepository;
import com.skala.helpdesk.repository.entity.Order;
import com.skala.helpdesk.tools.OrderTools;
import com.skala.helpdesk.tools.ToolCallTracker;
import com.skala.helpdesk.tools.ToolCallTracker;
import com.skala.helpdesk.tools.ToolMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;

class ToolAuthorizationTest {

    private OrderRepository orderRepository;
    private OrderTools orderTools;

    @BeforeEach
    void setUp() {
        orderRepository = mock(OrderRepository.class);
        HelpDeskProperties properties = new HelpDeskProperties(
                new HelpDeskProperties.Rag(5, 0.40),
                new HelpDeskProperties.Memory(20, 30),
                new HelpDeskProperties.Tool(5),
                new HelpDeskProperties.Input(4000),
                new HelpDeskProperties.Cache(true, 0.92, 200));
        orderTools = new OrderTools(
                orderRepository,
                tracker(),
                properties,
                new AuditLog(),
                new ToolMetrics(new SimpleMeterRegistry()));
    }

    @Test
    void ownedOrderCanBeRead() {
        when(orderRepository.findByIdAndOwnerId("12345", "user1"))
                .thenReturn(Optional.of(new Order("12345", "user1", "무선 키보드", "배송중", "2026-08-22",
                        "KB-100", null, 89000)));

        assertThat(orderTools.orderStatus("12345", contextOf("user1")))
                .contains("배송중", "2026-08-22");
    }

    @Test
    void anotherUsersOrderIsIndistinguishableFromMissingOrder() {
        when(orderRepository.findByIdAndOwnerId("99999", "user1")).thenReturn(Optional.empty());

        assertThat(orderTools.orderStatus("99999", contextOf("user1")))
                .isEqualTo("해당 주문을 찾을 수 없습니다.");
    }

    @Test
    void userIdComesOnlyFromToolContext() {
        when(orderRepository.findByIdAndOwnerId("99999", "user1")).thenReturn(Optional.empty());
        when(orderRepository.findByIdAndOwnerId("99999", "user2"))
                .thenReturn(Optional.of(new Order("99999", "user2", "헤드폰", "배송완료", "2026-08-19",
                        "HP-500", LocalDate.of(2026, 8, 19), 249000)));

        assertThat(orderTools.orderStatus("99999", contextOf("user1")))
                .isEqualTo("해당 주문을 찾을 수 없습니다.");
    }

    @Test
    void toolCallLimitIsEnforced() {
        ToolContext context = contextOf("user1");
        for (int count = 0; count < 5; count++) {
            orderTools.orderStatus("missing-" + count, context);
        }

        assertThatThrownBy(() -> orderTools.orderStatus("sixth", context))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("도구 호출 한도");
    }

    private ToolCallTracker tracker() {
        ToolCallTracker tracker = new ToolCallTracker();
        tracker.begin("test-trace");
        return tracker;
    }

    private ToolContext contextOf(String userId) {
        return new ToolContext(Map.of("userId", userId, "traceId", "test-trace"));
    }
}
