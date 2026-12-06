package ru.bank.core;

import java.math.BigDecimal;

public final class CheckingAccount extends Account {
    private final BigDecimal withdrawalLimit;
    public CheckingAccount(String id, String ownerId, BigDecimal balance, BigDecimal withdrawalLimit) {
        super(id, ownerId, balance);
        this.withdrawalLimit = Money.positive(withdrawalLimit);
    }
    @Override public BigDecimal availableFunds() { return balance(); }
    @Override public void validateDebit(BigDecimal amount) {
        Money.positive(amount);
        if (amount.compareTo(withdrawalLimit) > 0) throw new LimitExceededException();
        super.validateDebit(amount);
    }
    public BigDecimal withdrawalLimit() { return withdrawalLimit; }
}
