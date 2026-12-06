package ru.bank.core;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public class AuditLog {
    private final List<Transaction> entries = new ArrayList<>();
    synchronized void append(Transaction entry) { entries.add(java.util.Objects.requireNonNull(entry)); }
    public synchronized List<Transaction> snapshot() { return List.copyOf(entries); }
    public synchronized List<Transaction> accountStatement(String accountId, Instant from, Instant to) {
        return statement(java.util.Set.of(accountId), from, to);
    }

    synchronized List<Transaction> statement(java.util.Set<String> accounts, Instant from, Instant to) {
        if (from == null || to == null || to.isBefore(from)) throw new BankException("Некорректный период");
        return entries.stream().filter(e -> !e.timestamp().isBefore(from) && !e.timestamp().isAfter(to))
            .filter(e -> e.fromAccount() != null && accounts.contains(e.fromAccount())
                || e.toAccount() != null && accounts.contains(e.toAccount())).toList();
    }
}
