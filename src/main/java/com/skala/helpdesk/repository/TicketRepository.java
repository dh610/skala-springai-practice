package com.skala.helpdesk.repository;

import java.util.List;
import java.util.Optional;

import com.skala.helpdesk.repository.entity.Ticket;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TicketRepository extends JpaRepository<Ticket, String> {

    List<Ticket> findByStatusOrderByCreatedAtAsc(String status);

    Optional<Ticket> findFirstByOrderIdAndUserIdAndTypeAndStatus(
            String orderId,
            String userId,
            String type,
            String status);
}
