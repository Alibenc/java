package ru.bank.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FileAuditLogTest {
    @TempDir Path directory;

    private List<Account> opening() {
        return List.of(
            new CheckingAccount("A", "one", Money.of("100"), Money.of("50")),
            new SavingsAccount("B", "two", Money.of("100"), new BigDecimal("0.08")),
            new CreditAccount("C", "one", Money.zero(), Money.of("100"), new BigDecimal("0.20")));
    }

    private BankService bank(FileAuditLog log) {
        return new BankService(log, Clock.systemUTC(), opening());
    }

    @Test void replaysBalancesRejectionsAndSequence() {
        Path path = directory.resolve("journal.dat");
        List<Transaction> previous;
        try (FileAuditLog log = new FileAuditLog(path, opening())) {
            BankService bank = bank(log);
            bank.deposit("A", Money.of("5"));
            bank.transfer("A", "B", Money.of("25"));
            assertThrows(LimitExceededException.class, () -> bank.transfer("A", "B", Money.of("51")));
            bank.withdraw("C", Money.of("80"));
            bank.accrueSavingsInterest("B", 365);
            previous = log.snapshot();
        }

        try (FileAuditLog log = new FileAuditLog(path, opening())) {
            BankService bank = bank(log);
            assertEquals(Money.of("80"), bank.find("A").balance());
            assertEquals(Money.of("135"), bank.find("B").balance());
            assertEquals(Money.of("-80"), bank.find("C").balance());
            assertEquals(previous, log.snapshot());
            assertEquals(TransactionType.REJECTED, previous.get(2).type());
            assertEquals(6, bank.deposit("C", Money.of("1")).id());
        }
    }

    @Test void failedAtomicReplacementCannotDebitOrCredit() throws IOException {
        Path path = directory.resolve("journal.dat");
        try (FileAuditLog log = new FileAuditLog(path, opening())) {
            BankService bank = bank(log);
            bank.deposit("A", Money.of("5"));
            Path backup = Files.move(path, directory.resolve("previous.dat"));
            Files.createDirectory(path);
            assertThrows(AuditStorageException.class, () -> bank.transfer("A", "B", Money.of("30")));
            assertEquals(Money.of("105"), bank.find("A").balance());
            assertEquals(Money.of("100"), bank.find("B").balance());
            assertEquals(1, log.snapshot().size());
            Files.delete(path);
            Files.move(backup, path);
            assertThrows(AuditStorageException.class, () -> bank.deposit("A", Money.of("1")));
        }
        try (FileAuditLog log = new FileAuditLog(path, opening())) {
            BankService bank = bank(log);
            assertEquals(Money.of("105"), bank.find("A").balance());
            assertEquals(Money.of("100"), bank.find("B").balance());
            assertEquals(2, bank.transfer("A", "B", Money.of("30")).id());
        }
    }

    @Test void refusesCompetingWriterAndDetectsDamage() throws IOException {
        Path path = directory.resolve("journal.dat");
        try (FileAuditLog log = new FileAuditLog(path, opening())) {
            assertThrows(AuditStorageException.class, () -> new FileAuditLog(path, opening()));
            bank(log).deposit("A", Money.of("5"));
        }
        Files.writeString(path, Files.readString(path).replaceFirst("DEPOSIT", "TRANSFER"));
        assertThrows(AuditStorageException.class, () -> new FileAuditLog(path, opening()));
    }

    @Test void refusesRecoveryWithDifferentStartingBalances() {
        Path path = directory.resolve("journal.dat");
        try (FileAuditLog log = new FileAuditLog(path, opening())) {
            bank(log).withdraw("A", Money.of("1"));
        }
        List<Account> changed = List.of(new CheckingAccount("A", "one", Money.of("101"), Money.of("50")));
        assertThrows(AuditStorageException.class, () -> new FileAuditLog(path, changed));
    }
}
