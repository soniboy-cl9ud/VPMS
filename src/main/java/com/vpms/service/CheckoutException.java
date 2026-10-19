package com.vpms.service;

/** Static user-facing text; never contains raw JDBC error details. */
public final class CheckoutException extends Exception {
    public CheckoutException(String message) { super(message); }
}
