package com.vpms.service;

/** Contains only static user-facing messages, never raw JDBC error text. */
public final class CheckInException extends Exception {
    public CheckInException(String message) { super(message); }
}
