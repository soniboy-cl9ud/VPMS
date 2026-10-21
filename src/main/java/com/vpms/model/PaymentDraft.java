package com.vpms.model;

import java.math.BigDecimal;
import java.util.Objects;

/** One immutable request key and payload for one tender against one ledger target. */
public record PaymentDraft(String requestKey, PaymentKind kind, long targetId, BigDecimal amount,
                           PaymentMethod method, String reference) {
    public PaymentDraft {
        if (requestKey == null || !requestKey.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}"))
            throw new IllegalArgumentException("A payment request identifier is required.");
        Objects.requireNonNull(kind); Objects.requireNonNull(method);
        if (targetId <= 0 || amount == null || amount.signum() <= 0 || amount.scale() > 2
                || amount.compareTo(new BigDecimal("9999999999.99")) > 0)
            throw new IllegalArgumentException("Enter a positive amount with at most two decimal places.");
        amount = amount.setScale(2);
        reference = reference == null || reference.isBlank() ? null : reference.trim();
        if (reference != null && reference.length() > 100)
            throw new IllegalArgumentException("Payment reference must be at most 100 characters.");
        if (method != PaymentMethod.CASH && reference == null)
            throw new IllegalArgumentException("Enter the UPI or card payment reference.");
    }
}
