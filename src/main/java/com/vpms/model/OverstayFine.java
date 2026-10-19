package com.vpms.model;

import java.math.BigDecimal;

/** A separate fine ledger entry; payments and waivers never alter the parking charge. */
public record OverstayFine(long fineId, long intervals, BigDecimal amount, BigDecimal paid,
                           BigDecimal waived, BigDecimal outstanding) { }
