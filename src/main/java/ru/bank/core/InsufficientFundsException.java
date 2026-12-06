package ru.bank.core;

public final class InsufficientFundsException extends BankException {
    public InsufficientFundsException() { super("Недостаточно доступных средств"); }
}
