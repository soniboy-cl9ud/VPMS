package com.vpms.model;

import java.util.Optional;

/** A confirmed bill ID remains usable even when the post-commit detail read fails. */
public record CheckoutResult(long billId, long sessionId, Optional<ParkingBill> bill,
                             boolean recoveredExistingBill) { }
