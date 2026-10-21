package com.vpms.model;

import java.util.List;
import java.util.Optional;

public record PaymentWorkspace(List<PaymentTarget> targets, List<PaymentReceipt> receipts,
                               Optional<PendingPayment> pending) {
    public PaymentWorkspace { targets = List.copyOf(targets); receipts = List.copyOf(receipts); }
}
