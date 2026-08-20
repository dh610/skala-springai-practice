package com.skala.helpdesk.web.dto;

import java.time.Instant;

import com.skala.helpdesk.repository.entity.Ticket;

public record TicketView(
        String no,
        String orderId,
        String userId,
        String type,
        String reason,
        String status,
        Instant createdAt) {

    public static TicketView from(Ticket ticket) {
        return new TicketView(
                ticket.getNo(),
                ticket.getOrderId(),
                ticket.getUserId(),
                ticket.getType(),
                ticket.getReason(),
                ticket.getStatus(),
                ticket.getCreatedAt());
    }
}
