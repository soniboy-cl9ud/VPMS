package com.vpms.model;

import java.math.BigDecimal;
import java.time.Instant;

public record FineRecord(long id, long sessionId, long locationId, String plate, String slotCode,
                         String kind, String reason, BigDecimal amount, BigDecimal paid,
                         BigDecimal waived, BigDecimal outstanding, long issuedById, String issuedBy, Instant issuedAt) { }
