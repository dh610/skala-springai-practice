package com.skala.helpdesk.policy;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import com.skala.helpdesk.repository.ProductRepository;
import com.skala.helpdesk.repository.entity.Order;
import com.skala.helpdesk.repository.entity.Product;
import org.springframework.stereotype.Service;

/**
 * 반품 가능 여부 판정을 한 곳에 모은다.
 *
 * <p>판정 도구(checkReturnEligibility)와 접수 도구(createTicket)가 같은 규칙을 쓴다.
 * 접수 전에 판정을 먼저 하라고 프롬프트로 지시하면 모델이 연쇄 호출을 건너뛰거나
 * 예고만 하고 멈추는 일이 생긴다 — 규칙은 프롬프트가 아니라 코드가 강제해야 한다.
 */
@Service
public class ReturnEligibilityService {

    /** 반품교환규정.md의 "단순 변심 반품은 수령일로부터 7일 이내" 를 코드로 옮긴 값. */
    public static final int SIMPLE_CHANGE_RETURN_DAYS = 7;

    private final ProductRepository productRepository;

    public ReturnEligibilityService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    public Verdict evaluate(Order order) {
        Product product = order.getProductCode() == null ? null
                : productRepository.findById(order.getProductCode()).orElse(null);

        if (product != null && !product.isReturnable()) {
            return new Verdict(Outcome.BLOCKED_PRODUCT, product.getBlockReason(), null);
        }
        if (order.getDeliveredAt() == null) {
            return new Verdict(Outcome.NOT_DELIVERED,
                    "아직 배송이 완료되지 않아 반품 기간이 시작되지 않았습니다. 현재 상태는 %s입니다."
                            .formatted(order.getStatus()),
                    null);
        }

        long elapsed = ChronoUnit.DAYS.between(order.getDeliveredAt(), LocalDate.now());
        if (elapsed > SIMPLE_CHANGE_RETURN_DAYS) {
            return new Verdict(Outcome.EXPIRED,
                    "수령일 %s 로부터 %d일이 경과해 기준 %d일을 초과했습니다."
                            .formatted(order.getDeliveredAt(), elapsed, SIMPLE_CHANGE_RETURN_DAYS),
                    elapsed);
        }
        return new Verdict(Outcome.RETURNABLE,
                "수령일 %s · 경과 %d일 · 기준 %d일"
                        .formatted(order.getDeliveredAt(), elapsed, SIMPLE_CHANGE_RETURN_DAYS),
                elapsed);
    }

    public enum Outcome {
        RETURNABLE("반품가능"),
        EXPIRED("반품불가"),
        BLOCKED_PRODUCT("반품불가"),
        NOT_DELIVERED("판정불가");

        private final String label;

        Outcome(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public record Verdict(Outcome outcome, String reason, Long elapsedDays) {
        public boolean returnable() {
            return outcome == Outcome.RETURNABLE;
        }
    }
}
