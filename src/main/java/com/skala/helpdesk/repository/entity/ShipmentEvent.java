package com.skala.helpdesk.repository.entity;

import java.time.OffsetDateTime;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 배송 추적 이력 한 건. */
@Entity
@Table(name = "shipment_events")
public class ShipmentEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String orderId;
    private OffsetDateTime occurredAt;
    private String location;
    private String status;

    protected ShipmentEvent() {
    }

    public Long getId() {
        return id;
    }

    public String getOrderId() {
        return orderId;
    }

    public OffsetDateTime getOccurredAt() {
        return occurredAt;
    }

    public String getLocation() {
        return location;
    }

    public String getStatus() {
        return status;
    }
}
