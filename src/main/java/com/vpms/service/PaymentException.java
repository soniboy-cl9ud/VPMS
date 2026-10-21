package com.vpms.service;

/** A definite validation/rejection result, as distinct from an unconfirmed network outcome. */
public final class PaymentException extends Exception {
    public PaymentException(String message) { super(message); }
}
