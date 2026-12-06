package ru.bank.core;

import java.math.BigDecimal;
import java.util.Objects;

public abstract class Account {
    private final String id;
    private final String ownerId;
    private BigDecimal balance;
    private volatile Object balanceLock = this;

    protected Account(String id, String ownerId, BigDecimal initialBalance) {
        if (id == null || id.isBlank() || ownerId == null || ownerId.isBlank())
            throw new IllegalArgumentException("Account ID and owner ID are required");
        this.id = id; this.ownerId = ownerId;
        this.balance = Objects.requireNonNull(initialBalance).setScale(2, java.math.RoundingMode.UNNECESSARY);
        if (balance.signum() < 0) throw new IllegalArgumentException("Negative opening balance");
    }
    public final String id() { return id; }
    public final String ownerId() { return ownerId; }
    public final BigDecimal balance() {
        synchronized (balanceLock) { return balance; }
    }

    final synchronized void attachToBank(Object bankLock) {
        if (balanceLock != this) throw new BankException("Счёт уже принадлежит банку");
        balanceLock = bankLock;
    }
    public abstract BigDecimal availableFunds();
    public void validateDebit(BigDecimal amount) {
        Money.positive(amount);
        if (availableFunds().compareTo(amount) < 0) throw new InsufficientFundsException();
    }
    public void validateCredit(BigDecimal amount) { Money.positive(amount); }
    final void applyBalance(BigDecimal next) { balance = next; }
    public String type() { return getClass().getSimpleName(); }
}
