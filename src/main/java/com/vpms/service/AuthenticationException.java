package com.vpms.service;

public final class AuthenticationException extends Exception {
    public AuthenticationException() { super("Invalid username or password."); }
}
