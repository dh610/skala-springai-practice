package com.skala.helpdesk.repository;

import java.util.Optional;

import com.skala.helpdesk.repository.entity.Member;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MemberRepository extends JpaRepository<Member, String> {

    Optional<Member> findByUserId(String userId);
}
