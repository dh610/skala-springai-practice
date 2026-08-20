package com.skala.helpdesk.repository.entity;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "tickets")
public class Ticket {

    @Id
    private String no;
    private String orderId;
    private String userId;
    private String type;
    private String reason;
    private String status;
    private Instant createdAt;

    protected Ticket() {
    }

    public Ticket(
            String no,
            String orderId,
            String userId,
            String type,
            String reason,
            String status,
            Instant createdAt) {
        this.no = no;
        this.orderId = orderId;
        this.userId = userId;
        this.type = type;
        this.reason = reason;
        this.status = status;
        this.createdAt = createdAt;
    }

    /** 아직 승인 전인 티켓만 취소할 수 있다 — 승인된 처리는 되돌리지 않는다. */
    public void cancel() {
        this.status = "CANCELLED";
    }

    public void approve() {
        this.status = "APPROVED";
    }

    public String getNo() {
        return no;
    }

    public String getOrderId() {
        return orderId;
    }

    public String getUserId() {
        return userId;
    }

    public String getType() {
        return type;
    }

    public String getReason() {
        return reason;
    }

    public String getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
