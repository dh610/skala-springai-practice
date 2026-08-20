package com.skala.helpdesk.repository.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 상품별 반품 가능 여부와 회수 배송비. 반품 제한은 프롬프트가 아니라 데이터로 강제한다. */
@Entity
@Table(name = "products")
public class Product {

    @Id
    private String code;
    private String name;
    private String category;
    private boolean returnable;
    private int returnFee;
    private String blockReason;

    protected Product() {
    }

    public Product(String code, String name, String category,
                   boolean returnable, int returnFee, String blockReason) {
        this.code = code;
        this.name = name;
        this.category = category;
        this.returnable = returnable;
        this.returnFee = returnFee;
        this.blockReason = blockReason;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getCategory() {
        return category;
    }

    public boolean isReturnable() {
        return returnable;
    }

    public int getReturnFee() {
        return returnFee;
    }

    public String getBlockReason() {
        return blockReason;
    }
}
