package com.vpms.service;

import com.vpms.model.*;
import java.io.*;
import java.math.BigDecimal;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Local recovery data only; never contains database or application passwords. */
public final class FilePaymentJournal implements PaymentJournal {
    private static final Map<Path, Object> LOCKS = new ConcurrentHashMap<>();
    private final Path directory;
    public FilePaymentJournal(Path directory) { this.directory = directory.toAbsolutePath().normalize(); }
    public static FilePaymentJournal local() {
        return new FilePaymentJournal(Path.of(System.getProperty("vpms.paymentJournal", "config/pending-payments")));
    }
    @FunctionalInterface private interface Work<T> { T run(Path file) throws IOException; }
    private <T> T locked(long actorId, Work<T> work) throws IOException {
        if (actorId <= 0) throw new IllegalArgumentException("Invalid actor.");
        Files.createDirectories(directory);
        Path file = directory.resolve(actorId + ".properties");
        synchronized (LOCKS.computeIfAbsent(file, ignored -> new Object())) {
            try (var channel = FileChannel.open(directory.resolve(actorId + ".lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE); var lock = channel.lock()) {
                return work.run(file);
            }
        }
    }
    private Optional<PendingPayment> read(Path file) throws IOException {
        if (!Files.exists(file)) return Optional.empty();
        Properties p = new Properties();
        try (var input = Files.newInputStream(file)) { p.load(input); }
        try {
            return Optional.of(new PendingPayment(Long.parseLong(p.getProperty("actor")),
                    Long.parseLong(p.getProperty("location")), new PaymentDraft(p.getProperty("key"),
                    PaymentKind.valueOf(p.getProperty("kind")), Long.parseLong(p.getProperty("target")),
                    new BigDecimal(p.getProperty("amount")), PaymentMethod.valueOf(p.getProperty("method")),
                    p.getProperty("reference"))));
        } catch (RuntimeException failure) { throw new IOException("Pending payment recovery data is invalid.", failure); }
    }
    @Override public Optional<PendingPayment> load(long actorId) throws IOException {
        return locked(actorId, file -> {
            var payment = read(file);
            if (payment.isPresent() && payment.get().actorId() != actorId) throw new IOException("Pending actor mismatch.");
            return payment;
        });
    }
    @Override public void save(PendingPayment payment) throws IOException {
        locked(payment.actorId(), file -> {
            var existing = read(file);
            if (existing.isPresent() && !existing.get().equals(payment))
                throw new IOException("Resolve the existing pending payment first.");
            Properties p = new Properties(); var draft = payment.draft();
            p.setProperty("actor", Long.toString(payment.actorId()));
            p.setProperty("location", Long.toString(payment.locationId()));
            p.setProperty("key", draft.requestKey()); p.setProperty("kind", draft.kind().name());
            p.setProperty("target", Long.toString(draft.targetId())); p.setProperty("amount", draft.amount().toPlainString());
            p.setProperty("method", draft.method().name());
            if (draft.reference() != null) p.setProperty("reference", draft.reference());
            Path temporary = Files.createTempFile(directory, "payment-", ".tmp");
            try {
                try (var output = new FileOutputStream(temporary.toFile())) {
                    p.store(output, "VPMS unconfirmed payment recovery"); output.getFD().sync();
                }
                try { Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
                catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally { Files.deleteIfExists(temporary); }
            return null;
        });
    }
    @Override public void clear(long actorId, String key) throws IOException {
        locked(actorId, file -> {
            var existing = read(file);
            if (existing.isPresent() && existing.get().draft().requestKey().equals(key)) Files.delete(file);
            return null;
        });
    }
}
