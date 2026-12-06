package ru.bank.core;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class CreditAccount extends Account implements InterestBearing {
    private final BigDecimal creditLimit;
    private final BigDecimal annualRate;
    public CreditAccount(String id, String ownerId, BigDecimal balance, BigDecimal creditLimit, BigDecimal annualRate) {
        super(id, ownerId, balance);
        this.creditLimit = Money.positive(creditLimit);
        if (annualRate == null || annualRate.signum() < 0 || annualRate.compareTo(BigDecimal.ONE) > 0)
            throw new IllegalArgumentException("Rate must be between 0 and 1");
        this.annualRate = annualRate;
    }
    public BigDecimal debt() { return balance().min(Money.zero()).negate(); }
    @Override public BigDecimal availableFunds() { return balance().add(creditLimit); }
    @Override public void validateDebit(BigDecimal amount) {
        Money.positive(amount);
        if (availableFunds().compareTo(amount) < 0) throw new LimitExceededException();
    }
    @Override public BigDecimal calculateInterest(int days) {
        if (days < 0) throw new IllegalArgumentException("Days cannot be negative");
        return debt().multiply(annualRate).multiply(BigDecimal.valueOf(days))
            .divide(BigDecimal.valueOf(365), 2, RoundingMode.HALF_EVEN);
    }
    public BigDecimal annualRate() { return annualRate; }
    public BigDecimal creditLimit() { return creditLimit; }
}
