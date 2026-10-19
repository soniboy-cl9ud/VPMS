package com.vpms.dao;

import com.vpms.model.AuthenticatedUser;

/** Credential-bearing persistence object; it must never reach the UI or logs. */
public record LoginAccount(AuthenticatedUser user, String passwordHash, boolean active) {
    @Override
    public String toString() { return "LoginAccount[redacted]"; }
}
