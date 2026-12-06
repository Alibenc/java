package ru.bank.core;

public final class InvalidPinException extends BankException {
    public InvalidPinException() { super("Неверный PIN или карта недоступна"); }
}
