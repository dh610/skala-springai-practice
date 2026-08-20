package com.skala.helpdesk.audit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AuditLogTest {

    @Test
    void sensitiveNumbersAreMaskedBeforeStorage() {
        AuditLog auditLog = new AuditLog();

        auditLog.record("trace-1", "REQUEST", "user1",
                "주민번호 900101-1234567 카드 1234-5678-9012-3456");

        assertThat(auditLog.recent()).singleElement().satisfies(entry ->
                assertThat(entry.summary())
                        .doesNotContain("900101-1234567", "1234-5678-9012-3456")
                        .contains("마스킹"));
    }
}
