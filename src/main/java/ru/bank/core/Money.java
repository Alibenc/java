package ru.bank.core;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class Money {
    private Money() {}
    public static BigDecimal of(String value) {
        if (value == null || !value.matches("[+-]?[0-9]{1,18}([.,][0-9]{1,2})?"))
            throw new BankException("Некорректная сумма: до 18 цифр в рублях и до двух знаков после запятой");
        try { return new BigDecimal(value.replace(',', '.')).setScale(2, RoundingMode.UNNECESSARY); }
        catch (NumberFormatException | ArithmeticException ex) { throw new BankException("Некорректная сумма: используйте рубли и копейки"); }
    }
    public static BigDecimal positive(BigDecimal value) {
        if (value == null || value.signum() <= 0 || value.scale() < 0 || value.scale() > 2)
            throw new BankException("Сумма должна быть положительной, не более двух знаков после запятой");
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }
    public static BigDecimal zero() { return new BigDecimal("0.00"); }
}
