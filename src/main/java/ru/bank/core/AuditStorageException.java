package ru.bank.core;

public final class AuditStorageException extends IllegalStateException {
    AuditStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
