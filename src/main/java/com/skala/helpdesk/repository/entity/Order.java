package com.skala.helpdesk.repository.entity;

import java.time.LocalDate;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "orders")
public class Order {

    @Id
    private String id;
    private String ownerId;
    private String product;
    private String status;
    private String eta;
    private String productCode;
    private LocalDate deliveredAt;
    private int amount;

    protected Order() {
    }

    public Order(String id, String ownerId, String product, String status, String eta,
                 String productCode, LocalDate deliveredAt, int amount) {
        this.id = id;
        this.ownerId = ownerId;
        this.product = product;
        this.status = status;
        this.eta = eta;
        this.productCode = productCode;
        this.deliveredAt = deliveredAt;
        this.amount = amount;
    }

    public String getId() {
        return id;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public String getProduct() {
        return product;
    }

    public String getStatus() {
        return status;
    }

    public String getEta() {
        return eta;
    }

    public String getProductCode() {
        return productCode;
    }

    /** 반품 기간의 기산점. 아직 수령 전이면 null이다. */
    public LocalDate getDeliveredAt() {
        return deliveredAt;
    }

    public int getAmount() {
        return amount;
    }
}
