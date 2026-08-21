package com.skala.helpdesk.memory;

import com.skala.helpdesk.config.HelpDeskProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 대화 이력 보존 기간 관리.
 *
 * <p>마스킹으로 남지 않게 하는 값과 별개로, 주문·배송처럼 서비스에 필요해 저장할 수밖에 없는
 * 값은 보존 기간으로 관리한다. conversationId가 tenant:user:session 이라 사용자 단위 삭제도
 * 접두사 매칭으로 처리한다.
 */
@Service
public class ChatMemoryRetentionService {

    private static final Logger log = LoggerFactory.getLogger(ChatMemoryRetentionService.class);

    private final JdbcTemplate jdbcTemplate;
    private final HelpDeskProperties properties;

    public ChatMemoryRetentionService(JdbcTemplate jdbcTemplate, HelpDeskProperties properties) {
        this.jdbcTemplate = jdbcTemplate;
        this.properties = properties;
    }

    /** 매시 정각에 보존 기간이 지난 대화를 지운다. */
    @Scheduled(cron = "0 0 * * * *")
    @Transactional
    public int purgeExpired() {
        int days = properties.memory().retentionDays();
        int removed = jdbcTemplate.update(
                "DELETE FROM spring_ai_chat_memory WHERE \"timestamp\" < now() - (? || ' days')::interval",
                days);
        if (removed > 0) {
            log.info("대화 이력 보존 기간 정리 days={} removed={}", days, removed);
        }
        return removed;
    }

    /** 삭제 요청 대응 — 해당 사용자의 모든 세션을 지운다. */
    @Transactional
    public int purgeUser(String tenantId, String userId) {
        int removed = jdbcTemplate.update(
                "DELETE FROM spring_ai_chat_memory WHERE conversation_id LIKE ?",
                tenantId + ":" + userId + ":%");
        log.info("사용자 대화 이력 삭제 user={} removed={}", userId, removed);
        return removed;
    }
}
