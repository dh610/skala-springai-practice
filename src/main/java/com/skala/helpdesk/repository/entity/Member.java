package com.skala.helpdesk.repository.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 회원 등급과 연간 반품비 면제 사용 횟수. 규정을 개인에게 적용하기 위한 데이터다. */
@Entity
@Table(name = "members")
public class Member {

    @Id
    private String userId;
    private String tier;
    private int exemptionUsed;
    private int exemptionYear;

    protected Member() {
    }

    public Member(String userId, String tier, int exemptionUsed, int exemptionYear) {
        this.userId = userId;
        this.tier = tier;
        this.exemptionUsed = exemptionUsed;
        this.exemptionYear = exemptionYear;
    }

    /** 회원등급혜택.md 규정을 코드로 옮긴 값 — GOLD 연 2회, VIP 연 5회 면제. */
    public int exemptionLimit() {
        return switch (tier) {
            case "VIP" -> 5;
            case "GOLD" -> 2;
            default -> 0;
        };
    }

    public int exemptionRemaining() {
        return Math.max(0, exemptionLimit() - exemptionUsed);
    }

    public String getUserId() {
        return userId;
    }

    public String getTier() {
        return tier;
    }

    public int getExemptionUsed() {
        return exemptionUsed;
    }

    public int getExemptionYear() {
        return exemptionYear;
    }
}
