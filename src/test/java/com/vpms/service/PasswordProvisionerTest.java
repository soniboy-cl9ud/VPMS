package com.vpms.service;

import com.vpms.config.DatabaseConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class PasswordProvisionerTest {
    @TempDir Path directory;

    private DatabaseConfig runtime() throws Exception {
        Path file = directory.resolve("private-test.properties");
        Files.writeString(file, "db.username=runtime_test\ndb.password=synthetic-db-value\n");
        String previous = System.getProperty("vpms.config");
        try {
            System.setProperty("vpms.config", file.toString());
            return DatabaseConfig.load();
        } finally {
            if (previous == null) System.clearProperty("vpms.config");
            else System.setProperty("vpms.config", previous);
        }
    }

    @Test
    void successfulSetupBindsOnlyBcryptHashAndClosesOwnerConnection() throws Exception {
        var hasher = new PasswordHasher();
        var parameters = new java.util.HashMap<Integer, String>();
        var closed = new java.util.concurrent.atomic.AtomicBoolean();
        var statementClosed = new java.util.concurrent.atomic.AtomicBoolean();
        var statement = (java.sql.PreparedStatement) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{java.sql.PreparedStatement.class},
                (proxy, method, args) -> {
                    return switch (method.getName()) {
                        case "setString" -> { parameters.put((Integer) args[0], (String) args[1]); yield null; }
                        case "executeUpdate" -> 1;
                        case "close" -> { statementClosed.set(true); yield null; }
                        default -> throw new UnsupportedOperationException(method.getName());
                    };
                });
        var connection = (java.sql.Connection) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{java.sql.Connection.class},
                (proxy, method, args) -> {
                    return switch (method.getName()) {
                        case "prepareStatement" -> {
                            assertEquals("UPDATE app_user SET password_hash = ? WHERE username = ? AND is_active = 1", args[0]);
                            yield statement;
                        }
                        case "close" -> { closed.set(true); yield null; }
                        default -> throw new UnsupportedOperationException(method.getName());
                    };
                });
        var provisioner = new PasswordProvisioner(runtime(), hasher, owner -> {
            assertEquals("owner_test", owner.username());
            assertEquals("synthetic-owner-value", owner.password());
            return connection;
        });
        char[] owner = "synthetic-owner-value".toCharArray();
        char[] first = "Synthetic-new-password!".toCharArray();
        char[] second = first.clone();
        provisioner.setPassword("owner_test", owner, "admin", first, second);
        assertEquals("admin", parameters.get(2));
        assertTrue(parameters.get(1).startsWith("$2b$12$"));
        assertTrue(hasher.verify("Synthetic-new-password!".toCharArray(), parameters.get(1)));
        assertTrue(closed.get());
        assertTrue(statementClosed.get());
        assertArrayEquals(new char[owner.length], owner);
        assertArrayEquals(new char[first.length], first);
        assertArrayEquals(new char[second.length], second);
    }

    @Test
    void runtimeAccountCannotBeUsedForProvisioning() throws Exception {
        var provisioner = new PasswordProvisioner(runtime(), new PasswordHasher(), owner -> {
            fail("Runtime account should not reach the database"); return null;
        });
        assertThrows(IllegalArgumentException.class, () -> provisioner.setPassword("runtime_test",
                "synthetic".toCharArray(), "admin", "Synthetic-new-password!".toCharArray(),
                "Synthetic-new-password!".toCharArray()));
    }

    @Test
    void mismatchedPasswordsNeverConnectAndAllBuffersAreCleared() throws Exception {
        Path file = directory.resolve("private-test.properties");
        Files.writeString(file, "db.username=runtime_test\ndb.password=synthetic-db-value\n");
        String previous = System.getProperty("vpms.config");
        try {
            System.setProperty("vpms.config", file.toString());
            var provisioner = new PasswordProvisioner(DatabaseConfig.load(), new PasswordHasher());
            char[] owner = "synthetic-owner".toCharArray();
            char[] first = "Synthetic-new-password!".toCharArray();
            char[] second = "different-password".toCharArray();
            var failure = assertThrows(IllegalArgumentException.class,
                    () -> provisioner.setPassword("owner_test", owner, "admin", first, second));
            assertEquals("The new passwords do not match.", failure.getMessage());
            assertArrayEquals(new char[owner.length], owner);
            assertArrayEquals(new char[first.length], first);
            assertArrayEquals(new char[second.length], second);
        } finally {
            if (previous == null) System.clearProperty("vpms.config");
            else System.setProperty("vpms.config", previous);
        }
    }
}
