package com.vpms.model;

import java.time.Instant;

/** Local visit selector for issuing a fine; global plate history remains Admin-only. */
public record FineVisit(long sessionId, long locationId, String plate, String slotCode,
                        Instant enteredAt, Instant exitedAt) {
    @Override public String toString() {
        return "Visit #"+sessionId+" • "+plate+" • Slot "+slotCode+" • "+(exitedAt==null ? "Parked" : "Checked out");
    }
}
