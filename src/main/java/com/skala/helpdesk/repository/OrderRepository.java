package com.skala.helpdesk.repository;

import java.util.Optional;

import com.skala.helpdesk.repository.entity.Order;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<Order, String> {

    Optional<Order> findByIdAndOwnerId(String id, String ownerId);
}
