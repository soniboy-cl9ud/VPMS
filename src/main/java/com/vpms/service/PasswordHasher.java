package com.vpms.service;

import org.bouncycastle.crypto.generators.OpenBSDBCrypt;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;

/** OpenBSD bcrypt, random per-password salt, cost 12, with no silent truncation. */
public final class PasswordHasher {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String HASH_FORMAT = "\\$2[aby]\\$(1[0-4])\\$[./A-Za-z0-9]{53}";
    private final String dummyHash = OpenBSDBCrypt.generate("2b",
            "VPMS dummy verification value".toCharArray(), randomSalt(), 12);

    public String hash(char[] password) {
        if (password == null || password.length < 12 || !validLength(password)) {
            throw new IllegalArgumentException("Use at least 12 characters and at most 72 UTF-8 bytes.");
        }
        return OpenBSDBCrypt.generate("2b", password, randomSalt(), 12);
    }

    public boolean verify(char[] password, String encoded) {
        boolean supported = encoded != null && encoded.matches(HASH_FORMAT);
        boolean validInput = password != null && validLength(password);
        char[] candidate = validInput ? password : new char[]{'!'};
        try {
            boolean match = OpenBSDBCrypt.checkPassword(supported ? encoded : dummyHash, candidate);
            return validInput && supported && match;
        } catch (IllegalArgumentException invalidHash) {
            return false;
        }
    }

    private boolean validLength(char[] password) {
        for (char value : password) if (value == '\0') return false;
        var encoded = StandardCharsets.UTF_8.encode(CharBuffer.wrap(password));
        try { return encoded.remaining() > 0 && encoded.remaining() <= 72; }
        finally { if (encoded.hasArray()) Arrays.fill(encoded.array(), (byte) 0); }
    }

    private static byte[] randomSalt() {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        return salt;
    }
}
