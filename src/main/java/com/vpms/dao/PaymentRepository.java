package com.vpms.dao;

import com.vpms.model.*;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public interface PaymentRepository {
    List<PaymentTarget> targets(long actorId, long locationId) throws SQLException;
    Optional<PaymentTarget> target(long actorId, long locationId, PaymentKind kind, long targetId) throws SQLException;
    List<PaymentReceipt> receipts(long actorId, long locationId) throws SQLException;
    Optional<PaymentReceipt> receiptByKey(long actorId, String key) throws SQLException;
    long record(long actorId, PaymentDraft draft) throws SQLException;
}
