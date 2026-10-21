package com.vpms.model;

import java.math.BigDecimal;

public record PaymentTarget(PaymentKind kind, long id, long locationId, long sessionId, String plate,
                            String description, BigDecimal amount, BigDecimal paid,
                            BigDecimal waived, BigDecimal outstanding) {
    @Override public String toString() {
        return kind + " #" + id + " • " + plate + " • Due INR " + outstanding.toPlainString();
    }
}
