package ru.bank.core;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

class BankServiceTest {
    BankService bank;
    AuditLog log;
    @BeforeEach void setup() {
        log = new AuditLog();
        bank = new BankService(log, Clock.fixed(Instant.parse("2026-01-15T12:00:00Z"), ZoneOffset.UTC));
        bank.open(new CheckingAccount("A", "u", Money.of("1000"), Money.of("500")));
        bank.open(new SavingsAccount("B", "u", Money.of("500"), new BigDecimal("0.10")));
        bank.open(new CreditAccount("C", "u", Money.zero(), Money.of("200"), new BigDecimal("0.20")));
    }
    @Test void deposit() { bank.deposit("A", Money.of("20")); assertEquals(Money.of("1020"), bank.find("A").balance()); }
    @Test void withdraw() { bank.withdraw("A", Money.of("100")); assertEquals(Money.of("900"), bank.find("A").balance()); }
    @Test void transfer() { bank.transfer("A","B",Money.of("50")); assertEquals(Money.of("950"), bank.find("A").balance()); assertEquals(Money.of("550"), bank.find("B").balance()); }
    @Test void transferPreservesTotal() { BigDecimal total=bank.totalBalance(); bank.transfer("A","B",Money.of("50")); assertEquals(total, bank.totalBalance()); }
    @Test void transferAuditIsSingleEntry() { bank.transfer("A","B",Money.of("50")); assertEquals(1, log.snapshot().size()); assertEquals(TransactionType.TRANSFER,log.snapshot().get(0).type()); }
    @Test void invalidDestinationDoesNotDebit() { assertThrows(BankException.class,()->bank.transfer("A","missing",Money.of("20"))); assertEquals(Money.of("1000"),bank.find("A").balance()); }
    @Test void selfTransferRejected() { assertThrows(BankException.class,()->bank.transfer("A","A",Money.of("20"))); }
    @Test void duplicateAccountRejected() { assertThrows(BankException.class,()->bank.open(new CheckingAccount("A","x",Money.zero(),Money.of("50")))); }
    @Test void missingAccountRejected() { assertThrows(BankException.class,()->bank.find("missing")); }
    @Test void accountIsOwned() { assertEquals(3,bank.accountsOf("u").size()); assertTrue(bank.accountsOf("other").isEmpty()); }
    @Test void exceedingWithdrawalLimit() { assertThrows(LimitExceededException.class,()->bank.withdraw("A",Money.of("501"))); }
    @Test void insufficientFunds() { assertThrows(InsufficientFundsException.class,()->bank.withdraw("B",Money.of("501"))); }
    @Test void creditAccountCanBorrow() { bank.withdraw("C",Money.of("150")); assertEquals(Money.of("-150"),bank.find("C").balance()); }
    @Test void creditLimitEnforced() { assertThrows(LimitExceededException.class,()->bank.withdraw("C",Money.of("201"))); }
    @Test void creditRepayment() { bank.withdraw("C",Money.of("100")); bank.deposit("C",Money.of("40")); assertEquals(Money.of("60"),((CreditAccount)bank.find("C")).debt()); }
    @Test void savingsInterest() { assertEquals(Money.of("50"),((SavingsAccount)bank.find("B")).calculateInterest(365)); }
    @Test void accrueSavingsInterest() { bank.accrueSavingsInterest("B",365); assertEquals(Money.of("550"),bank.find("B").balance()); }
    @Test void noInterestOnChecking() { assertThrows(BankException.class,()->bank.accrueSavingsInterest("A",30)); }
    @Test void creditInterest() { bank.withdraw("C",Money.of("100")); assertEquals(Money.of("20"),((CreditAccount)bank.find("C")).calculateInterest(365)); }
    @Test void noNegativeDays() { assertThrows(IllegalArgumentException.class,()->((SavingsAccount)bank.find("B")).calculateInterest(-1)); }
    @Test void immutableSnapshot() { bank.deposit("A",Money.of("1")); assertThrows(UnsupportedOperationException.class,()->log.snapshot().clear()); }
    @Test void statementByAccount() { bank.deposit("A",Money.of("1")); bank.deposit("B",Money.of("1")); assertEquals(1,log.accountStatement("A",Instant.EPOCH,Instant.parse("2027-01-01T00:00:00Z")).size()); }
    @Test void emptyStatement() { assertTrue(log.accountStatement("A",Instant.EPOCH,Instant.parse("2025-01-01T00:00:00Z")).isEmpty()); }
    @Test void invalidStatementPeriod() { assertThrows(BankException.class,()->log.accountStatement("A",Instant.now(),Instant.EPOCH)); }
    @Test void auditFailureDoesNotChangeBalances() {
        AuditLog failing = new AuditLog() { @Override public synchronized void append(Transaction tx) { throw new IllegalStateException("disk unavailable"); } };
        BankService service = new BankService(failing,Clock.systemUTC());
        service.open(new CheckingAccount("X","u",Money.of("100"),Money.of("500")));
        service.open(new SavingsAccount("Y","u",Money.zero(),new BigDecimal("0.10")));
        assertThrows(IllegalStateException.class,()->service.transfer("X","Y",Money.of("20")));
        assertEquals(Money.of("100"),service.find("X").balance()); assertEquals(Money.zero(),service.find("Y").balance());
    }
    @Test void randomizedOperationsMatchIndependentCentLedger() {
        Random random = new Random(42);
        String[] ids = {"A", "B", "C"};
        long[] balances = {100_000, 50_000, 0};
        long[] minimum = {0, 0, -20_000};
        int rejected = 0;
        for (int step = 0; step < 1000; step++) {
            int operation = random.nextInt(3);
            int source = random.nextInt(ids.length);
            int target = (source + 1 + random.nextInt(2)) % ids.length;
            long cents = 1 + random.nextInt(60_000);
            BigDecimal amount = BigDecimal.valueOf(cents, 2);
            boolean valid = operation == 0 || (balances[source] - cents >= minimum[source]
                && (source != 0 || cents <= 50_000));
            Runnable command = () -> {
                switch (operation) {
                    case 0 -> bank.deposit(ids[source], amount);
                    case 1 -> bank.withdraw(ids[source], amount);
                    case 2 -> bank.transfer(ids[source], ids[target], amount);
                }
            };
            BigDecimal before = bank.totalBalance();
            if (valid) {
                command.run();
                if (operation == 0) balances[source] += cents;
                else balances[source] -= cents;
                if (operation == 2) {
                    balances[target] += cents;
                    assertEquals(before, bank.totalBalance());
                }
            } else {
                assertThrows(BankException.class, command::run);
                assertEquals(before, bank.totalBalance());
                rejected++;
            }
            for (int i = 0; i < ids.length; i++) {
                assertEquals(BigDecimal.valueOf(balances[i], 2), bank.find(ids[i]).balance(), "Step " + step);
                assertTrue(balances[i] >= minimum[i]);
            }
        }
        assertEquals(1000, log.snapshot().size());
        assertTrue(rejected > 0);
        assertEquals(rejected, log.snapshot().stream().filter(e -> e.type() == TransactionType.REJECTED).count());
    }

    @Test void statementIncludesBothBoundariesAndOnlyRelevantAccounts() {
        Instant now = Instant.parse("2026-01-15T12:00:00Z");
        Transaction transfer = bank.transfer("A", "B", Money.of("10"));
        assertThrows(InsufficientFundsException.class, () -> bank.withdraw("B", Money.of("600")));
        assertEquals(java.util.List.of(transfer), log.accountStatement("A", now, now));
        assertEquals(2, log.accountStatement("B", now, now).size());
        assertTrue(log.accountStatement("B", now.minusSeconds(1), now.minusNanos(1)).isEmpty());
        assertTrue(log.accountStatement("B", now.plusNanos(1), now.plusSeconds(1)).isEmpty());
        assertTrue(log.accountStatement("C", now, now).isEmpty());
    }

    @Test void interestUsesHalfEvenAndCreditEstimateDoesNotPost() {
        bank.open(new SavingsAccount("D", "u", Money.of("1"), new BigDecimal("0.025")));
        assertEquals(Money.of("0.02"), bank.accrueSavingsInterest("D", 365).amount());
        assertEquals(Money.of("1.02"), bank.find("D").balance());
        assertEquals(Money.zero(), bank.estimateCreditInterest("C", 365));
        bank.withdraw("C", Money.of("200"));
        assertEquals(Money.of("40"), bank.estimateCreditInterest("C", 365));
        assertEquals(Money.of("-200"), bank.find("C").balance());
        assertEquals(2, log.snapshot().size());
    }

    @ParameterizedTest @ValueSource(strings={"0","-1","-100.50"})
    void rejectsNonPositiveAmounts(String value) { assertThrows(BankException.class,()->bank.deposit("A",Money.of(value))); }
    @ParameterizedTest @ValueSource(strings={"abc","1.001","2.3456"})
    void rejectsInvalidMoney(String value) { assertThrows(BankException.class,()->Money.of(value)); }
}
