package com.vpms.service;

import com.vpms.model.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.math.BigDecimal;
import java.nio.file.*;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class FilePaymentJournalTest {
    @TempDir Path directory;
    private PendingPayment payment() { return new PendingPayment(2,10,new PaymentDraft(UUID.randomUUID().toString(),PaymentKind.FINE,3,
            new BigDecimal("25.50"),PaymentMethod.UPI,"TEST-REFERENCE")); }
    @Test void survivesASecondInstanceAndClearsOnlyMatchingRequest() throws Exception {
        var first=new FilePaymentJournal(directory); var payment=payment(); first.save(payment);
        var second=new FilePaymentJournal(directory); assertEquals(payment,second.load(2).orElseThrow());
        second.clear(2,UUID.randomUUID().toString()); assertTrue(first.load(2).isPresent());
        second.clear(2,payment.draft().requestKey()); assertTrue(first.load(2).isEmpty());
    }
    @Test void anotherPayloadCannotOverwriteAnUnresolvedTender() throws Exception {
        var journal=new FilePaymentJournal(directory); var payment=payment(); journal.save(payment);
        assertThrows(java.io.IOException.class,() -> new FilePaymentJournal(directory).save(payment()));
        assertEquals(payment,journal.load(2).orElseThrow()); journal.save(payment);
    }
    @Test void malformedRecoveryDataStopsInsteadOfStartingANewTender() throws Exception {
        Files.writeString(directory.resolve("2.properties"),"actor=2\nlocation=10\nkey=invalid");
        assertThrows(java.io.IOException.class,() -> new FilePaymentJournal(directory).load(2));
    }
}
