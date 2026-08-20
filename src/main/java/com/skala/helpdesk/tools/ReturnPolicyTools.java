package com.skala.helpdesk.tools;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import com.skala.helpdesk.audit.AuditLog;
import com.skala.helpdesk.config.HelpDeskProperties;
import com.skala.helpdesk.repository.MemberRepository;
import com.skala.helpdesk.repository.OrderRepository;
import com.skala.helpdesk.repository.ProductRepository;
import com.skala.helpdesk.repository.entity.Member;
import com.skala.helpdesk.repository.entity.Order;
import com.skala.helpdesk.repository.entity.Product;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * 규정을 "읽는" 것이 아니라 "적용하는" 도구들.
 *
 * <p>조회 도구와 달리 returnDirect를 쓰지 않는다. 판정 결과는 모델이 규정 근거(RAG)와 함께
 * 설명해 주는 편이 사용자에게 유용하기 때문이다. 대신 판정 자체는 코드가 계산해 명시 토큰
 * (판정=..., 반품비=...)으로 돌려주고, 시스템 프롬프트가 이 값을 바꾸지 못하게 못박는다.
 */
@Component
public class ReturnPolicyTools {

    /** 반품교환규정.md의 "단순 변심 반품은 수령일로부터 7일 이내" 를 코드로 옮긴 값. */
    private static final int SIMPLE_CHANGE_RETURN_DAYS = 7;

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final MemberRepository memberRepository;
    private final ToolCallTracker tracker;
    private final HelpDeskProperties properties;
    private final AuditLog auditLog;
    private final ToolMetrics toolMetrics;

    public ReturnPolicyTools(
            OrderRepository orderRepository,
            ProductRepository productRepository,
            MemberRepository memberRepository,
            ToolCallTracker tracker,
            HelpDeskProperties properties,
            AuditLog auditLog,
            ToolMetrics toolMetrics) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.memberRepository = memberRepository;
        this.tracker = tracker;
        this.properties = properties;
        this.auditLog = auditLog;
        this.toolMetrics = toolMetrics;
    }

    @Tool(description = """
            특정 주문이 지금 반품 가능한지 판정한다. 사용자가 '이거 반품 돼요?',
            '반품 신청할 수 있나요?'처럼 가능 여부를 물을 때 사용한다.
            수령일 경과일수와 상품의 반품 제한을 함께 계산해 판정을 돌려준다.
            반품비 금액은 이 도구가 계산하지 않는다.
            """)
    public String checkReturnEligibility(
            @ToolParam(description = "판정할 주문번호. 예: 12300") String orderId,
            ToolContext context) {
        boolean ok = false;
        try {
            tracker.markCall(properties.tool().maxCalls());
            String userId = ToolSupport.userId(context);
            Order order = orderRepository.findByIdAndOwnerId(orderId.trim(), userId).orElse(null);
            if (order == null) {
                return audit(context, userId, "checkReturnEligibility", orderId,
                        "해당 주문을 찾을 수 없습니다.");
            }
            ok = true;

            Product product = order.getProductCode() == null ? null
                    : productRepository.findById(order.getProductCode()).orElse(null);

            if (product != null && !product.isReturnable()) {
                return audit(context, userId, "checkReturnEligibility", orderId,
                        "판정=반품불가 · 주문 %s(%s) · 사유=%s"
                                .formatted(order.getId(), order.getProduct(),
                                        product.getBlockReason()));
            }
            if (order.getDeliveredAt() == null) {
                return audit(context, userId, "checkReturnEligibility", orderId,
                        "판정=판정불가 · 주문 %s(%s) · 사유=아직 배송이 완료되지 않아 반품 기간이 시작되지 않았습니다. 현재 상태는 %s입니다."
                                .formatted(order.getId(), order.getProduct(), order.getStatus()));
            }

            long elapsed = ChronoUnit.DAYS.between(order.getDeliveredAt(), LocalDate.now());
            String verdict = elapsed <= SIMPLE_CHANGE_RETURN_DAYS ? "반품가능" : "반품불가";
            return audit(context, userId, "checkReturnEligibility", orderId,
                    "판정=%s · 주문 %s(%s) · 수령일 %s · 경과 %d일 · 기준 %d일"
                            .formatted(verdict, order.getId(), order.getProduct(),
                                    order.getDeliveredAt(), elapsed, SIMPLE_CHANGE_RETURN_DAYS));
        } finally {
            toolMetrics.record("checkReturnEligibility", ok);
        }
    }

    @Tool(description = """
            단순 변심 반품 시 고객이 실제로 부담할 회수 배송비를 계산한다.
            사용자가 '반품비 얼마예요?', '반품 비용 드나요?'처럼 금액을 물을 때 사용한다.
            회원 등급의 연간 면제 잔여 횟수를 반영한 최종 금액을 돌려준다.
            반품 가능 여부 자체는 이 도구가 판정하지 않는다.
            """)
    public String estimateReturnFee(
            @ToolParam(description = "반품비를 계산할 주문번호. 예: 12300") String orderId,
            ToolContext context) {
        boolean ok = false;
        try {
            tracker.markCall(properties.tool().maxCalls());
            String userId = ToolSupport.userId(context);
            Order order = orderRepository.findByIdAndOwnerId(orderId.trim(), userId).orElse(null);
            if (order == null) {
                return audit(context, userId, "estimateReturnFee", orderId,
                        "해당 주문을 찾을 수 없습니다.");
            }
            ok = true;

            Product product = order.getProductCode() == null ? null
                    : productRepository.findById(order.getProductCode()).orElse(null);
            int baseFee = product == null ? 0 : product.getReturnFee();

            Member member = memberRepository.findByUserId(userId).orElse(null);
            String tier = member == null ? "BASIC" : member.getTier();
            int remaining = member == null ? 0 : member.exemptionRemaining();
            boolean exempt = remaining > 0 && baseFee > 0;

            return audit(context, userId, "estimateReturnFee", orderId,
                    "반품비=%d원 · 주문 %s(%s) · 기본 회수비 %d원 · 등급 %s · 연간 면제 잔여 %d회 · 면제적용=%s"
                            .formatted(exempt ? 0 : baseFee, order.getId(), order.getProduct(),
                                    baseFee, tier, remaining, exempt ? "예" : "아니오"));
        } finally {
            toolMetrics.record("estimateReturnFee", ok);
        }
    }

    @Tool(description = """
            요청한 사용자 본인의 회원 등급과 남은 혜택을 조회한다.
            '내 등급 뭐예요?', '나 VIP 맞나요?'처럼 본인 등급을 물을 때 사용한다.
            다른 사용자의 등급은 조회할 수 없다.
            """)
    public String myMembership(ToolContext context) {
        boolean ok = false;
        try {
            tracker.markCall(properties.tool().maxCalls());
            String userId = ToolSupport.userId(context);
            Member member = memberRepository.findByUserId(userId).orElse(null);
            ok = member != null;
            String result = member == null
                    ? "회원 등급 정보를 찾을 수 없습니다."
                    : "등급 %s · %d년 반품비 면제 %d/%d회 사용 · 잔여 %d회".formatted(
                            member.getTier(), member.getExemptionYear(),
                            member.getExemptionUsed(), member.exemptionLimit(),
                            member.exemptionRemaining());
            return audit(context, userId, "myMembership", "-", result);
        } finally {
            toolMetrics.record("myMembership", ok);
        }
    }

    private String audit(ToolContext context, String userId, String tool, String arg, String result) {
        auditLog.record(ToolSupport.traceId(context), "TOOL", userId,
                "name=%s args={orderId=%s} result=%s".formatted(tool, arg, result));
        return result;
    }
}
