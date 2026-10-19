package com.vpms.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PasswordHasherTest {
    private final PasswordHasher passwords = new PasswordHasher();

    @Test
    void saltedHashesVerifyOnlyTheCorrectPassword() {
        char[] password = "Synthetic-unit-password!".toCharArray();
        String first = passwords.hash(password);
        String second = passwords.hash(password);
        assertTrue(first.startsWith("$2b$12$"));
        assertNotEquals(first, second);
        assertTrue(passwords.verify(password, first));
        assertFalse(passwords.verify("wrong-password".toCharArray(), first));
        assertFalse(first.contains("Synthetic"));
    }

    @Test
    void nullPlaintextAndMalformedHashesCannotEnableLogin() {
        char[] password = "Synthetic-unit-password!".toCharArray();
        for (String bad : new String[]{null, "", "Synthetic-unit-password!", "$2b$12$broken",
                "$2b$31$....................................................."}) {
            assertFalse(passwords.verify(password, bad));
        }
    }

    @Test
    void bcryptLimitUsesUtf8BytesAndNeverSilentlyTruncates() {
        assertThrows(IllegalArgumentException.class, () -> passwords.hash("a".repeat(73).toCharArray()));
        assertThrows(IllegalArgumentException.class, () -> passwords.hash("é".repeat(37).toCharArray()));
        assertThrows(IllegalArgumentException.class, () -> passwords.hash("short".toCharArray()));
        assertThrows(IllegalArgumentException.class, () -> passwords.hash("long\0password-value".toCharArray()));
        String valid = passwords.hash("a".repeat(72).toCharArray());
        assertTrue(passwords.verify("a".repeat(72).toCharArray(), valid));
        assertFalse(passwords.verify("a".repeat(73).toCharArray(), valid));
    }
}
