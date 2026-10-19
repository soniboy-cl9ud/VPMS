package com.vpms.dao;

import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class JdbcCheckoutRepositoryTest {
    @Test
    void checkoutBindsActorVisitAndServerTimeInUtcAndReadsBillId() throws Exception {
        State state = new State();
        assertEquals(88, new JdbcCheckoutRepository(state::open).checkOut(2, 44));
        assertEquals(Map.of(1, 2L, 2, 44L, 3, state.time), state.parameters);
        assertEquals(Types.BIGINT, state.outType);
        assertEquals(1, state.closed);
        assertEquals(1, state.callsClosed);
    }

    @Test
    void deadlocksUseFreshConnectionsAndStopAfterThreeAttempts() throws Exception {
        State recovered = new State();
        recovered.failures = 2;
        recovered.failure = new SQLException("Synthetic deadlock", "40001", 1213);
        assertEquals(88, new JdbcCheckoutRepository(recovered::open).checkOut(2, 44));
        assertEquals(3, recovered.opens);
        assertEquals(3, recovered.closed);
        State exhausted = new State();
        exhausted.failures = 9;
        exhausted.failure = new SQLException("Synthetic lock timeout", "HY000", 1205);
        assertThrows(SQLException.class, () -> new JdbcCheckoutRepository(exhausted::open).checkOut(2, 44));
        assertEquals(3, exhausted.opens);
    }

    @Test
    void networkErrorsAreNotReplayedAndEnclosingTransactionIsNotAllowed() {
        State network = new State();
        network.failures = 1;
        network.failure = new SQLException("Synthetic network interruption", "08S01");
        assertSame(network.failure, assertThrows(SQLException.class,
                () -> new JdbcCheckoutRepository(network::open).checkOut(2, 44)));
        assertEquals(1, network.opens);
        State transaction = new State();
        transaction.autoCommit = false;
        assertThrows(SQLException.class, () -> new JdbcCheckoutRepository(transaction::open).checkOut(2, 44));
        assertEquals(0, transaction.executions);
        assertEquals(1, transaction.closed);
    }

    @Test
    void missingOutParameterIsAmbiguousAndIsNotReplayed() {
        State state = new State();
        state.missingBill = true;
        var failure = assertThrows(SQLException.class, () -> new JdbcCheckoutRepository(state::open).checkOut(2, 44));
        assertEquals("08007", failure.getSQLState());
        assertEquals(1, state.opens);
    }

    private static final class State {
        final Timestamp time = Timestamp.from(Instant.parse("2026-10-19T06:30:00.123456Z"));
        final Map<Integer, Object> parameters = new HashMap<>();
        int opens, closed, callsClosed, executions, failures, outType;
        boolean autoCommit = true, missingBill;
        SQLException failure;
        Connection open() {
            opens++;
            return proxy(Connection.class, (method, args) -> switch (method) {
                case "getAutoCommit" -> autoCommit;
                case "prepareStatement" -> {
                    assertEquals("SELECT UTC_TIMESTAMP(6)", args[0]);
                    yield proxy(PreparedStatement.class, (name, values) -> switch (name) {
                        case "executeQuery" -> proxy(ResultSet.class, (rowName, rowValues) -> switch (rowName) {
                            case "next" -> true;
                            case "getTimestamp" -> { utc(rowValues[1]); yield time; }
                            case "close" -> null;
                            default -> throw new AssertionError(rowName);
                        });
                        case "close" -> null;
                        default -> throw new AssertionError(name);
                    });
                }
                case "prepareCall" -> {
                    assertEquals("{CALL sp_check_out(?, ?, ?, ?)}", args[0]);
                    yield proxy(CallableStatement.class, (name, values) -> switch (name) {
                        case "setLong" -> { parameters.put((Integer) values[0], values[1]); yield null; }
                        case "setTimestamp" -> { utc(values[2]); parameters.put((Integer) values[0], values[1]); yield null; }
                        case "registerOutParameter" -> { assertEquals(4, values[0]); outType = (Integer) values[1]; yield null; }
                        case "execute" -> { executions++; if (failures-- > 0) throw failure; yield false; }
                        case "getLong" -> { assertEquals(4, values[0]); yield missingBill ? 0L : 88L; }
                        case "wasNull" -> missingBill;
                        case "close" -> { callsClosed++; yield null; }
                        default -> throw new AssertionError(name);
                    });
                }
                case "close" -> { closed++; yield null; }
                // No Java commit(), rollback() or setAutoCommit(): the procedure owns the transaction.
                default -> throw new AssertionError(method);
            });
        }
        static void utc(Object value) { assertEquals("UTC", ((Calendar) value).getTimeZone().getID()); }
    }
    @FunctionalInterface private interface Invocation { Object call(String name, Object[] args) throws Throwable; }
    private static <T> T proxy(Class<T> type, Invocation invocation) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> invocation.call(method.getName(), args)));
    }
}
