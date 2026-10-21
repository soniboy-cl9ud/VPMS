package com.vpms.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

public record PaymentReceipt(long id, PaymentKind kind, long targetId, long locationId, String locationName,
                             String plate, BigDecimal amount, PaymentMethod method, String reference,
                             String requestKey, long collectedById, String collectedBy, Instant paidAt) {
    public boolean matches(long actorId, long location, PaymentDraft draft) {
        return collectedById == actorId && locationId == location && kind == draft.kind()
                && targetId == draft.targetId() && amount.compareTo(draft.amount()) == 0
                && method == draft.method() && Objects.equals(reference, draft.reference())
                && requestKey.equals(draft.requestKey());
    }
}
