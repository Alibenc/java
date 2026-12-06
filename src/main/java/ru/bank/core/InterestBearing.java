package ru.bank.core;

import java.math.BigDecimal;

public interface InterestBearing {
    BigDecimal calculateInterest(int days);
}
