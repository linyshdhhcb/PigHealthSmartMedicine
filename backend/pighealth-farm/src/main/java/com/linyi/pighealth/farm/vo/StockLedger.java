package com.linyi.pighealth.farm.vo;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record StockLedger(List<Entry> items, UUID nextCursor, List<ExitTotal> exits) {
    public record Entry(UUID id, String type, OffsetDateTime happenedAt, String reason, String code,
                        String pen, int delta, int balance, UUID correctsId, long rowVersion,
                        int effectiveCount, String movement, String earTags, OffsetDateTime occurredAt,
                        String exitCategory) {}
    public record ExitTotal(String category, long heads) {}
}
