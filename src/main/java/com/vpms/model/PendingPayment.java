package com.vpms.model;

public record PendingPayment(long actorId, long locationId, PaymentDraft draft) {
    public PendingPayment {
        if (actorId <= 0 || locationId <= 0 || draft == null) throw new IllegalArgumentException("Invalid pending payment.");
    }
}
