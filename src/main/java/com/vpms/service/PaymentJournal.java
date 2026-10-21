package com.vpms.service;

import com.vpms.model.PendingPayment;
import java.io.IOException;
import java.util.Optional;

public interface PaymentJournal {
    Optional<PendingPayment> load(long actorId) throws IOException;
    void save(PendingPayment payment) throws IOException;
    void clear(long actorId, String requestKey) throws IOException;
}
