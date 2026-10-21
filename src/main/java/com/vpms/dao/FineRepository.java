package com.vpms.dao;

import com.vpms.model.*;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

public interface FineRepository {
    UserRole currentRole(long actorId) throws SQLException;
    List<FineVisit> visits(long actorId, long locationId) throws SQLException;
    List<FineRecord> fines(long actorId, long locationId) throws SQLException;
    List<WaiverRecord> waivers(long actorId, long locationId) throws SQLException;
    long issue(long actorId, long sessionId, BigDecimal amount, String reason) throws SQLException;
    long request(long actorId, long fineId, BigDecimal amount, String reason) throws SQLException;
    void decide(long actorId, long waiverId, boolean approve, BigDecimal amount, String reason) throws SQLException;
}
