package com.vpms.model;

import java.util.Optional;

public record PaymentResult(long receiptId, Optional<PaymentReceipt> receipt, boolean recovered,
                            boolean journalCleanupRequired) { }
