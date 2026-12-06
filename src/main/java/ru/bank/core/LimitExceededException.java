package ru.bank.core;

public final class LimitExceededException extends BankException {
    public LimitExceededException() { super("Превышен установленный лимит"); }
}
