package com.vpms.service;

import com.vpms.dao.PaymentRepository;
import com.vpms.model.*;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Optional;

public final class PaymentService {
    private final DashboardService dashboard;
    private final PaymentRepository payments;
    private final PaymentJournal journal;
    public PaymentService(DashboardService dashboard, PaymentRepository payments, PaymentJournal journal) {
        this.dashboard=dashboard; this.payments=payments; this.journal=journal;
    }
    private void requireLocation(AuthenticatedUser actor, long location) throws SQLException {
        if (dashboard.locations(actor).stream().noneMatch(value -> value.id()==location))
            throw new SecurityException("Location access denied.");
    }
    public PaymentWorkspace workspace(AuthenticatedUser actor, long location) throws SQLException, IOException {
        requireLocation(actor, location);
        return new PaymentWorkspace(payments.targets(actor.id(), location), payments.receipts(actor.id(), location), journal.load(actor.id()));
    }
    public PaymentResult record(AuthenticatedUser actor, long location, PaymentDraft draft)
            throws SQLException, PaymentException, IOException {
        requireLocation(actor, location);
        var pending = journal.load(actor.id());
        if (pending.isPresent() && !pending.get().equals(new PendingPayment(actor.id(), location, draft)))
            throw new PaymentException("Resolve the saved unconfirmed payment before starting another payment.");
        var existing = payments.receiptByKey(actor.id(), draft.requestKey());
        if (existing.isPresent()) return recover(actor, location, draft, existing.get());
        var target = payments.target(actor.id(), location, draft.kind(), draft.targetId());
        if (target.isEmpty() || draft.amount().compareTo(target.get().outstanding()) > 0) {
            journal.clear(actor.id(), draft.requestKey());
            throw new PaymentException("Amount exceeds the current balance or the charge is unavailable. Refresh and review it.");
        }
        // This must succeed durably BEFORE any financial write. Same actor/different payload cannot overwrite it.
        journal.save(new PendingPayment(actor.id(), location, draft));
        long id;
        try { id = payments.record(actor.id(), draft); }
        catch (SQLException failure) {
            try {
                existing = payments.receiptByKey(actor.id(), draft.requestKey());
                if (existing.isPresent()) return recover(actor, location, draft, existing.get());
            } catch (SQLException readFailure) { failure.addSuppressed(readFailure); }
            if ("45000".equals(failure.getSQLState()) || failure.getErrorCode()==1062) {
                journal.clear(actor.id(), draft.requestKey());
                throw new PaymentException("Payment was rejected. Refresh and review the balance, reference and location access.");
            }
            throw failure; // Keep the journal/key for an explicit identical retry after an uncertain outcome.
        }
        Optional<PaymentReceipt> receipt;
        try { receipt=payments.receiptByKey(actor.id(), draft.requestKey()).filter(value -> value.id()==id); }
        catch (SQLException unavailable) { receipt=Optional.empty(); }
        return new PaymentResult(id, receipt, false, !clear(actor.id(), draft.requestKey()));
    }
    private PaymentResult recover(AuthenticatedUser actor, long location, PaymentDraft draft, PaymentReceipt receipt)
            throws PaymentException {
        if (!receipt.matches(actor.id(), location, draft))
            throw new PaymentException("The saved payment identifier belongs to different payment details. Review receipts.");
        return new PaymentResult(receipt.id(), Optional.of(receipt), true, !clear(actor.id(), draft.requestKey()));
    }
    private boolean clear(long actor, String key) {
        try { journal.clear(actor, key); return true; }
        catch (IOException unavailable) { return false; } // Confirmed money stays confirmed, even on a local disk error.
    }
}
