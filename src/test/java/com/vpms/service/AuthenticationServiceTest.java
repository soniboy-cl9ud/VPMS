package com.vpms.service;

import com.vpms.dao.LoginAccount;
import com.vpms.dao.UserRepository;
import com.vpms.model.AuthenticatedUser;
import com.vpms.model.UserRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import java.sql.SQLException;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AuthenticationServiceTest {
    private final PasswordHasher hasher = new PasswordHasher();
    private final String hash = hasher.hash("Synthetic-login-password!".toCharArray());
    private final AuthenticatedUser admin = new AuthenticatedUser(1, "admin", "Test Admin", UserRole.ADMIN);

    @Test
    void correctPasswordReturnsDatabaseIdentityAndClearsInput() throws Exception {
        UserRepository repository = name -> {
            assertEquals("admin", name);
            return Optional.of(new LoginAccount(admin, hash, true));
        };
        char[] input = "Synthetic-login-password!".toCharArray();
        var result = new AuthenticationService(repository, hasher).login(" admin ", input);
        assertEquals(admin, result);
        assertArrayEquals(new char[input.length], input);
    }

    @Test
    void unknownInactiveUnprovisionedAndWrongPasswordHaveTheSameFailure() {
        for (Optional<LoginAccount> candidate : java.util.List.of(
                Optional.<LoginAccount>empty(), Optional.of(new LoginAccount(admin, null, true)),
                Optional.of(new LoginAccount(admin, hash, false)),
                Optional.of(new LoginAccount(admin, hash, true)))) {
            char[] input = "wrong-password".toCharArray();
            var failure = assertThrows(AuthenticationException.class,
                    () -> new AuthenticationService(name -> candidate, hasher).login("admin", input));
            assertEquals("Invalid username or password.", failure.getMessage());
            assertArrayEquals(new char[input.length], input);
        }
    }

    @Test
    void databaseFailureAlsoClearsPassword() {
        char[] input = "Synthetic-login-password!".toCharArray();
        var auth = new AuthenticationService(name -> { throw new SQLException("synthetic database failure"); }, hasher);
        assertThrows(SQLException.class, () -> auth.login("admin", input));
        assertArrayEquals(new char[input.length], input);
    }

    @Test
    void sqlSyntaxInUsernameIsOnlyPassedAsDataToRepository() {
        var auth = new AuthenticationService(name -> {
            assertEquals("' OR '1'='1", name);
            return Optional.empty();
        }, hasher);
        assertThrows(AuthenticationException.class,
                () -> auth.login("' OR '1'='1", "Synthetic-login-password!".toCharArray()));
    }

    @Test
    void invalidUsernameNeverQueriesDatabase() {
        var auth = new AuthenticationService(name -> { fail("Unexpected database lookup"); return Optional.empty(); }, hasher);
        assertThrows(AuthenticationException.class, () -> auth.login(" ", new char[0]));
        assertThrows(AuthenticationException.class, () -> auth.login("a".repeat(51), new char[0]));
    }

    @Test
    void loginAccountToStringCannotRevealHash() {
        assertEquals("LoginAccount[redacted]", new LoginAccount(admin, hash, true).toString());
    }
}
