package com.skala.helpdesk.tools;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

import com.skala.helpdesk.audit.AuditLog;
import com.skala.helpdesk.config.HelpDeskProperties;
import com.skala.helpdesk.repository.OrderRepository;
import com.skala.helpdesk.repository.ShipmentEventRepository;
import com.skala.helpdesk.repository.entity.Order;
import com.skala.helpdesk.repository.entity.ShipmentEvent;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/** 사실 조회 도구 — 모델이 값을 고쳐 쓰지 못하도록 결과를 그대로 돌려준다(returnDirect). */
@Component
public class OrderQueryTools {

    private static final DateTimeFormatter EVENT_TIME =
            DateTimeFormatter.ofPattern("MM-dd HH:mm");
    /** DB는 UTC로 돌려준다 — 고객에게 보이는 시각은 반드시 현지 시간대로 환산한다. */
    private static final ZoneId DISPLAY_ZONE = ZoneId.of("Asia/Seoul");

    private final OrderRepository orderRepository;
    private final ShipmentEventRepository shipmentEventRepository;
    private final ToolCallTracker tracker;
    private final HelpDeskProperties properties;
    private final AuditLog auditLog;
    private final ToolMetrics toolMetrics;

    public OrderQueryTools(
            OrderRepository orderRepository,
            ShipmentEventRepository shipmentEventRepository,
            ToolCallTracker tracker,
            HelpDeskProperties properties,
            AuditLog auditLog,
            ToolMetrics toolMetrics) {
        this.orderRepository = orderRepository;
        this.shipmentEventRepository = shipmentEventRepository;
        this.tracker = tracker;
        this.properties = properties;
        this.auditLog = auditLog;
        this.toolMetrics = toolMetrics;
    }

    @Tool(
            returnDirect = true,
            resultConverter = PlainTextToolCallResultConverter.class,
            description = """
            요청한 사용자 본인의 주문 목록을 최근 순으로 조회한다.
            '내 주문 보여줘', '주문 내역 알려줘'처럼 주문번호를 모른 채 물을 때 사용한다.
            특정 주문 하나의 상태만 물을 때는 이 도구를 쓰지 않는다.
            """)
    public String listMyOrders(ToolContext context) {
        boolean ok = false;
        try {
            tracker.markCall(ToolSupport.traceId(context), properties.tool().maxCalls(), true);
            String userId = ToolSupport.userId(context);
            List<Order> orders = orderRepository.findByOwnerIdOrderByIdDesc(userId);
            ok = !orders.isEmpty();
            String result = orders.isEmpty()
                    ? "조회 가능한 주문이 없습니다."
                    : orders.stream()
                            .map(order -> "주문 %s · %s · %s · %,d원".formatted(
                                    order.getId(), order.getProduct(),
                                    order.getStatus(), order.getAmount()))
                            .collect(Collectors.joining("\n"));
            auditLog.record(ToolSupport.traceId(context), "TOOL", userId,
                    "name=listMyOrders args={} result=%d건".formatted(orders.size()));
            return result;
        } finally {
            toolMetrics.record("listMyOrders", ok);
        }
    }

    @Tool(
            returnDirect = true,
            resultConverter = PlainTextToolCallResultConverter.class,
            description = """
            주문이 거쳐 온 배송 추적 이력 전체를 시간 순으로 조회한다.
            '어디까지 왔어요?', '어디쯤이에요?', '추적 정보 보여줘', '지금 어디 있어요?'처럼
            한 줄 상태가 아니라 이동 경로·위치를 물을 때 사용한다.
            상태와 도착 예정일만 필요하면 이 도구가 아니라 orderStatus를 사용한다.
            """)
    public String trackShipment(
            @ToolParam(description = "추적할 주문번호. 예: 12345") String orderId,
            ToolContext context) {
        boolean ok = false;
        try {
            tracker.markCall(ToolSupport.traceId(context), properties.tool().maxCalls(), true);
            String userId = ToolSupport.userId(context);
            Order order = orderRepository.findByIdAndOwnerId(orderId.trim(), userId).orElse(null);
            if (order == null) {
                auditLog.record(ToolSupport.traceId(context), "TOOL", userId,
                        "name=trackShipment args={orderId=%s} result=없음".formatted(orderId.trim()));
                return "해당 주문을 찾을 수 없습니다.";
            }

            List<ShipmentEvent> events =
                    shipmentEventRepository.findByOrderIdOrderByOccurredAtAsc(order.getId());
            ok = true;
            String result = events.isEmpty()
                    ? "주문 %s · 아직 등록된 배송 추적 이력이 없습니다.".formatted(order.getId())
                    : "주문 %s · %s\n%s".formatted(order.getId(), order.getProduct(),
                            events.stream()
                                    .map(event -> "  %s · %s · %s".formatted(
                                            event.getOccurredAt()
                                                    .atZoneSameInstant(DISPLAY_ZONE)
                                                    .format(EVENT_TIME),
                                            event.getLocation(), event.getStatus()))
                                    .collect(Collectors.joining("\n")));
            auditLog.record(ToolSupport.traceId(context), "TOOL", userId,
                    "name=trackShipment args={orderId=%s} result=%d건"
                            .formatted(order.getId(), events.size()));
            return result;
        } finally {
            toolMetrics.record("trackShipment", ok);
        }
    }
}
