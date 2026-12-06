package ru.bank.core;

import java.util.Objects;

public final class BankCard {
    private final String number, ownerId, pin;
    private int failedAttempts;
    private boolean blocked;
    public BankCard(String number, String ownerId, String pin) {
        if (number == null || number.isBlank() || ownerId == null || ownerId.isBlank()
            || pin == null || !pin.matches("[0-9]{4}")) throw new IllegalArgumentException("Invalid card details");
        this.number = number; this.ownerId = ownerId; this.pin = pin;
    }
    public String number() { return number; }
    public String ownerId() { return ownerId; }
    public synchronized void authenticate(String candidate) {
        if (blocked) throw new InvalidPinException();
        if (!Objects.equals(pin, candidate)) {
            if (++failedAttempts >= 3) blocked = true;
            throw new InvalidPinException();
        }
        failedAttempts = 0;
    }
    public synchronized boolean blocked() { return blocked; }
}
