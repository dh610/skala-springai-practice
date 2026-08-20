package com.skala.helpdesk.repository;

import java.util.List;

import com.skala.helpdesk.repository.entity.ShipmentEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShipmentEventRepository extends JpaRepository<ShipmentEvent, Long> {

    List<ShipmentEvent> findByOrderIdOrderByOccurredAtAsc(String orderId);
}
