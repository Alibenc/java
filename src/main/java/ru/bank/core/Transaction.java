package ru.bank.core;

import java.math.BigDecimal;
import java.time.Instant;

public record Transaction(long id, Instant timestamp, TransactionType type,
                          String fromAccount, String toAccount, BigDecimal amount, String description) {}
