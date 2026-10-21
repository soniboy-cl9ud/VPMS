package com.vpms.model;

import java.math.BigDecimal;
import java.time.Instant;

public record WaiverRecord(long id, long fineId, long sessionId, long locationId, String plate,
                           BigDecimal requestedAmount, String requestReason, long requestedById,
                           String requestedBy, Instant requestedAt, String status, BigDecimal approvedAmount,
                           Long decidedById, String decidedBy, Instant decidedAt, String decisionReason,
                           BigDecimal fineOutstanding) { }
