package ru.bank.core;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class SavingsAccount extends Account implements InterestBearing {
    private final BigDecimal annualRate;
    public SavingsAccount(String id, String ownerId, BigDecimal balance, BigDecimal annualRate) {
        super(id, ownerId, balance);
        if (annualRate == null || annualRate.signum() < 0 || annualRate.compareTo(BigDecimal.ONE) > 0)
            throw new IllegalArgumentException("Rate must be between 0 and 1");
        this.annualRate = annualRate;
    }
    @Override public BigDecimal availableFunds() { return balance(); }
    @Override public BigDecimal calculateInterest(int days) {
        if (days < 0) throw new IllegalArgumentException("Days cannot be negative");
        return balance().multiply(annualRate).multiply(BigDecimal.valueOf(days))
            .divide(BigDecimal.valueOf(365), 2, RoundingMode.HALF_EVEN);
    }
    public BigDecimal annualRate() { return annualRate; }
}
