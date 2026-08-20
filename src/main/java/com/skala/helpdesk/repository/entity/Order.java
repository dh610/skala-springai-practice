package com.skala.helpdesk.repository.entity;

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

    protected Order() {
    }

    public Order(String id, String ownerId, String product, String status, String eta) {
        this.id = id;
        this.ownerId = ownerId;
        this.product = product;
        this.status = status;
        this.eta = eta;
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
}
