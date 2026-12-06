package ru.bank.core;

public record Client(String id, String name) {
    public Client { if (id == null || id.isBlank() || name == null || name.isBlank()) throw new IllegalArgumentException(); }
}
