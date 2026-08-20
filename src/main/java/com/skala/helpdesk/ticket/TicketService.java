package com.skala.helpdesk.ticket;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.skala.helpdesk.repository.TicketRepository;
import com.skala.helpdesk.repository.entity.Ticket;
import com.skala.helpdesk.web.dto.TicketView;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TicketService {

    private static final String PENDING = "PENDING";

    private final TicketRepository ticketRepository;

    public TicketService(TicketRepository ticketRepository) {
        this.ticketRepository = ticketRepository;
    }

    @Transactional
    public RequestResult request(String orderId, String userId, String type, String reason) {
        String normalizedType = normalizeType(type);
        String normalizedReason = reason == null ? "" : reason.trim();
        if (normalizedReason.isBlank()) {
            throw new IllegalArgumentException("교환 또는 환불 사유가 필요합니다.");
        }

        return ticketRepository.findFirstByOrderIdAndUserIdAndTypeAndStatus(
                        orderId, userId, normalizedType, PENDING)
                .map(ticket -> new RequestResult(ticket, false))
                .orElseGet(() -> new RequestResult(ticketRepository.save(new Ticket(
                        "T-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT),
                        orderId,
                        userId,
                        normalizedType,
                        normalizedReason,
                        PENDING,
                        Instant.now())), true));
    }

    @Transactional(readOnly = true)
    public List<TicketView> pending() {
        return ticketRepository.findByStatusOrderByCreatedAtAsc(PENDING).stream()
                .map(TicketView::from)
                .toList();
    }

    @Transactional
    public TicketView approve(String no) {
        Ticket ticket = ticketRepository.findById(no)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "티켓을 찾을 수 없습니다."));
        if (!PENDING.equals(ticket.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 처리된 티켓입니다.");
        }
        ticket.approve();
        return TicketView.from(ticket);
    }

    /**
     * 본인 소유의 PENDING 티켓만 취소한다.
     *
     * <p>소유자가 다르면 "없음"과 구분되지 않는 결과를 돌려준다 — 남의 티켓이 존재한다는
     * 사실 자체가 새어 나가지 않게 하기 위함이다.
     */
    @Transactional
    public CancelResult cancel(String no, String userId) {
        Ticket ticket = ticketRepository.findById(no).orElse(null);
        if (ticket == null || !ticket.getUserId().equals(userId)) {
            return CancelResult.NOT_FOUND;
        }
        if (!PENDING.equals(ticket.getStatus())) {
            return CancelResult.NOT_CANCELLABLE;
        }
        ticket.cancel();
        return CancelResult.CANCELLED;
    }

    public enum CancelResult {
        CANCELLED,
        NOT_CANCELLABLE,
        NOT_FOUND
    }

    private String normalizeType(String type) {
        String normalized = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        if (!normalized.equals("EXCHANGE") && !normalized.equals("REFUND")) {
            throw new IllegalArgumentException("요청 유형은 EXCHANGE 또는 REFUND여야 합니다.");
        }
        return normalized;
    }

    public record RequestResult(Ticket ticket, boolean created) {
    }
}
