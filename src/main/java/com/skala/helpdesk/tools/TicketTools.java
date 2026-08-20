package com.skala.helpdesk.tools;

import com.skala.helpdesk.audit.AuditLog;
import com.skala.helpdesk.config.HelpDeskProperties;
import com.skala.helpdesk.repository.OrderRepository;
import com.skala.helpdesk.ticket.TicketService;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
public class TicketTools {

    private final OrderRepository orderRepository;
    private final TicketService ticketService;
    private final ToolCallTracker tracker;
    private final HelpDeskProperties properties;
    private final AuditLog auditLog;
    private final ToolMetrics toolMetrics;

    public TicketTools(
            OrderRepository orderRepository,
            TicketService ticketService,
            ToolCallTracker tracker,
            HelpDeskProperties properties,
            AuditLog auditLog,
            ToolMetrics toolMetrics) {
        this.orderRepository = orderRepository;
        this.ticketService = ticketService;
        this.tracker = tracker;
        this.properties = properties;
        this.auditLog = auditLog;
        this.toolMetrics = toolMetrics;
    }

    @Tool(
            returnDirect = true,
            resultConverter = PlainTextToolCallResultConverter.class,
            description = """
            교환 또는 환불 티켓을 실제로 접수하는 유일한 방법이다.
            사용자가 '교환 접수해줘', '환불 신청해줘'처럼 행동을 요청하고 주문번호와 사유를 말하면
            반드시 이 도구를 호출한다. 예: '주문 12345가 작아서 L로 교환 접수해줘'이면
            orderId=12345, type=EXCHANGE, reason='상품이 작음, 희망 옵션 L'로 호출한다.
            유형은 EXCHANGE 또는 REFUND다. 접수만 하며 즉시 처리되지 않고 담당자 승인 후 진행된다.
            도구를 호출하지 않은 채 접수 중이거나 접수됐다고 말해서는 안 된다.
            """)
    public String createTicket(
            @ToolParam(description = "주문번호. 예: 12345") String orderId,
            @ToolParam(description = "요청 유형: EXCHANGE 또는 REFUND") String type,
            @ToolParam(description = "교환 또는 환불 사유") String reason,
            ToolContext context) {
        boolean ok = false;
        try {
            tracker.markCall(properties.tool().maxCalls());
            String userId = userId(context);
            String normalizedOrderId = orderId.trim();

            if (orderRepository.findByIdAndOwnerId(normalizedOrderId, userId).isEmpty()) {
                return auditedResult(
                        context, userId, normalizedOrderId, type, reason, "해당 주문을 찾을 수 없습니다.");
            }

            TicketService.RequestResult result = ticketService.request(normalizedOrderId, userId, type, reason);
            ok = true;
            if (!result.created()) {
                return auditedResult(context, userId, normalizedOrderId, type, reason,
                        "이미 승인 대기 중인 티켓 %s가 있습니다.".formatted(result.ticket().getNo()));
            }
            return auditedResult(context, userId, normalizedOrderId, type, reason,
                    "티켓 %s를 접수했습니다. 현재 상태는 PENDING이며 담당자 승인 후 처리됩니다."
                            .formatted(result.ticket().getNo()));
        } finally {
            toolMetrics.record("createTicket", ok);
        }
    }

    private String userId(ToolContext context) {
        Object userId = context == null ? null : context.getContext().get("userId");
        if (userId == null) {
            throw new IllegalStateException("ToolContext에 userId가 없습니다.");
        }
        return userId.toString();
    }

    private String auditedResult(
            ToolContext context,
            String userId,
            String orderId,
            String type,
            String reason,
            String result) {
        Object traceId = context == null ? null : context.getContext().get("traceId");
        auditLog.record(traceId == null ? "unknown" : traceId.toString(), "TOOL", userId,
                "name=createTicket args={orderId=%s,type=%s,reason=%s} result=%s"
                        .formatted(orderId, type, reason, result));
        return result;
    }
}
