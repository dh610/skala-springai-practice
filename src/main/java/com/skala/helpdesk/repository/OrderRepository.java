package com.skala.helpdesk.repository;

import java.util.List;
import java.util.Optional;

import com.skala.helpdesk.repository.entity.Order;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<Order, String> {

    Optional<Order> findByIdAndOwnerId(String id, String ownerId);

    /** 목록 조회에도 소유자 조건이 쿼리 안에 들어간다 — 권한은 프롬프트가 아니라 여기서 강제된다. */
    List<Order> findByOwnerIdOrderByIdDesc(String ownerId);
}
