package com.skala.helpdesk.web.dto;

import java.util.List;

public record StreamMetadata(List<Source> sources, boolean toolUsed, String traceId) {
}
