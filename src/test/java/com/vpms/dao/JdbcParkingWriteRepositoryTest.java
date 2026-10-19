package com.vpms.dao;

import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class JdbcParkingWriteRepositoryTest {
    @Test
    void callUsesServerTimeUtcParametersAndReturnsReceiptWithoutJavaCommit() throws Exception {
        State state = new State();
        var entry = new JdbcParkingWriteRepository(state::open).checkIn(2, 1, "MH12AB1234", 2, 8);
        assertEquals(Map.of(1, 2L, 2, 1L, 3, "MH12AB1234", 4, 2, 5, 8L, 6, state.time), state.parameters);
        assertEquals(state.time.toInstant(), entry.enteredAt());
        assertEquals(77, entry.sessionId());
        assertEquals(Types.BIGINT, state.outType);
        assertEquals(1, state.opens);
        assertEquals(1, state.closed);
        assertEquals(1, state.callsClosed);
    }

    @Test
    void deadlockRetriesTheWholeCallOnFreshConnectionsWithinBound() throws Exception {
        State state = new State();
        state.failures = 2;
        state.error = new SQLException("Synthetic deadlock", "40001", 1213);
        assertEquals(77, new JdbcParkingWriteRepository(state::open).checkIn(2, 1, "MH12AB1234", 2, 8).sessionId());
        assertEquals(3, state.opens);
        assertEquals(3, state.closed);
    }

    @Test
    void retryLimitIsThreeAndNetworkFailuresAreNeverReplayed() {
        State deadlock = new State();
        deadlock.failures = 9;
        deadlock.error = new SQLException("Synthetic lock wait", "HY000", 1205);
        assertThrows(SQLException.class,
                () -> new JdbcParkingWriteRepository(deadlock::open).checkIn(2, 1, "MH12AB1234", 2, 8));
        assertEquals(3, deadlock.opens);
        State network = new State();
        network.failures = 1;
        network.error = new SQLException("Synthetic network failure", "08S01");
        assertSame(network.error, assertThrows(SQLException.class,
                () -> new JdbcParkingWriteRepository(network::open).checkIn(2, 1, "MH12AB1234", 2, 8)));
        assertEquals(1, network.opens);
    }

    @Test
    void enclosingTransactionIsRejectedBeforeCallingProcedure() {
        State state = new State();
        state.autoCommit = false;
        assertThrows(SQLException.class,
                () -> new JdbcParkingWriteRepository(state::open).checkIn(2, 1, "MH12AB1234", 2, 8));
        assertEquals(0, state.executions);
        assertEquals(1, state.closed);
    }

    private static final class State {
        final Timestamp time = Timestamp.from(Instant.parse("2026-10-19T10:00:00.123456Z"));
        final Map<Integer, Object> parameters = new HashMap<>();
        int opens, closed, callsClosed, failures, executions, outType;
        boolean autoCommit = true;
        SQLException error;
        Connection open() {
            opens++;
            return proxy(Connection.class, (method, args) -> switch (method) {
                case "getAutoCommit" -> autoCommit;
                case "prepareStatement" -> {
                    assertEquals("SELECT UTC_TIMESTAMP(6)", args[0]);
                    yield proxy(PreparedStatement.class, (statementMethod, statementArgs) -> switch (statementMethod) {
                        case "executeQuery" -> proxy(ResultSet.class, (rowMethod, rowArgs) -> switch (rowMethod) {
                            case "next" -> true;
                            case "getTimestamp" -> { assertUtc(rowArgs[1]); yield time; }
                            case "close" -> null;
                            default -> throw new AssertionError(rowMethod);
                        });
                        case "close" -> null;
                        default -> throw new AssertionError(statementMethod);
                    });
                }
                case "prepareCall" -> {
                    assertEquals("{CALL sp_check_in(?, ?, ?, ?, ?, ?, ?)}", args[0]);
                    yield proxy(CallableStatement.class, (callMethod, callArgs) -> switch (callMethod) {
                        case "setLong", "setInt", "setString" -> { parameters.put((Integer) callArgs[0], callArgs[1]); yield null; }
                        case "setTimestamp" -> { assertUtc(callArgs[2]); parameters.put((Integer) callArgs[0], callArgs[1]); yield null; }
                        case "registerOutParameter" -> { assertEquals(7, callArgs[0]); outType = (Integer) callArgs[1]; yield null; }
                        case "execute" -> { executions++; if (failures-- > 0) throw error; yield false; }
                        case "getLong" -> 77L;
                        case "wasNull" -> false;
                        case "close" -> { callsClosed++; yield null; }
                        default -> throw new AssertionError(callMethod);
                    });
                }
                case "close" -> { closed++; yield null; }
                // commit/setAutoCommit deliberately absent: the procedure owns its transaction.
                default -> throw new AssertionError(method);
            });
        }
        private static void assertUtc(Object value) { assertEquals("UTC", ((Calendar) value).getTimeZone().getID()); }
    }

    @FunctionalInterface private interface Invocation { Object call(String name, Object[] args) throws Throwable; }
    private static <T> T proxy(Class<T> type, Invocation invocation) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> invocation.call(method.getName(), args)));
    }
}
