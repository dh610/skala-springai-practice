package com.skala.helpdesk.tools;

import com.skala.helpdesk.audit.AuditLog;
import com.skala.helpdesk.config.HelpDeskProperties;
import com.skala.helpdesk.repository.OrderRepository;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
public class OrderTools {

    private final OrderRepository orderRepository;
    private final ToolCallTracker tracker;
    private final HelpDeskProperties properties;
    private final AuditLog auditLog;
    private final ToolMetrics toolMetrics;

    public OrderTools(
            OrderRepository orderRepository,
            ToolCallTracker tracker,
            HelpDeskProperties properties,
            AuditLog auditLog,
            ToolMetrics toolMetrics) {
        this.orderRepository = orderRepository;
        this.tracker = tracker;
        this.properties = properties;
        this.auditLog = auditLog;
        this.toolMetrics = toolMetrics;
    }

    @Tool(
            returnDirect = true,
            resultConverter = PlainTextToolCallResultConverter.class,
            description = """
            주문 상태와 예상 도착일을 조회한다. 사용자가 주문번호를 말하면서
            '어디쯤이야', '상태 알려줘', '배송 언제 와'처럼 실시간 주문 정보를 물으면 반드시 사용한다.
            주문번호가 없으면 도구를 호출하지 말고 사용자에게 주문번호를 물어본다.
            """)
    public String orderStatus(
            @ToolParam(description = "조회할 주문번호. 예: 12345") String orderId,
            ToolContext context) {
        boolean ok = false;
        try {
            tracker.markCall(properties.tool().maxCalls());
            String userId = userId(context);
            var order = orderRepository.findByIdAndOwnerId(orderId.trim(), userId);
            ok = order.isPresent();
            String result = order
                    .map(value -> "주문 %s · 상품 %s · 상태 %s · 예상 도착일 %s"
                            .formatted(value.getId(), value.getProduct(), value.getStatus(), value.getEta()))
                    .orElse("해당 주문을 찾을 수 없습니다.");
            auditLog.record(traceId(context), "TOOL", userId,
                    "name=orderStatus args={orderId=%s} result=%s".formatted(orderId.trim(), result));
            return result;
        } finally {
            toolMetrics.record("orderStatus", ok);
        }
    }

    private String userId(ToolContext context) {
        Object userId = context == null ? null : context.getContext().get("userId");
        if (userId == null) {
            throw new IllegalStateException("ToolContext에 userId가 없습니다.");
        }
        return userId.toString();
    }

    private String traceId(ToolContext context) {
        Object traceId = context == null ? null : context.getContext().get("traceId");
        return traceId == null ? "unknown" : traceId.toString();
    }
}
