package com.skala.helpdesk.audit;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

@Component
public class AuditLog {

    private static final int MAX_ENTRIES = 500;
    private static final Pattern RESIDENT_NUMBER = Pattern.compile("\\b\\d{6}-?[1-4]\\d{6}\\b");
    private static final Pattern CARD_NUMBER = Pattern.compile("\\b(?:\\d[ -]?){13,19}\\b");

    private final ConcurrentLinkedDeque<AuditEntry> entries = new ConcurrentLinkedDeque<>();

    public void record(String traceId, String category, String userId, String summary) {
        entries.addLast(new AuditEntry(
                Instant.now(), traceId, category, userId, sanitize(summary)));
        while (entries.size() > MAX_ENTRIES) {
            entries.pollFirst();
        }
    }

    public List<AuditEntry> recent() {
        return entries.reversed().stream().toList();
    }

    public void clear() {
        entries.clear();
    }

    String sanitize(String value) {
        if (value == null) {
            return "";
        }
        String masked = RESIDENT_NUMBER.matcher(value).replaceAll("[주민등록번호 마스킹]");
        masked = CARD_NUMBER.matcher(masked).replaceAll("[카드번호 마스킹]");
        return masked.length() <= 500 ? masked : masked.substring(0, 500) + "...";
    }

    public record AuditEntry(
            Instant timestamp,
            String traceId,
            String category,
            String userId,
            String summary) {
    }
}
