package ru.bank.core;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class AtmService {
    private final BankService bank;
    private final AuthService auth;

    public AtmService(BankService bank, AuthService auth) {
        this.bank = bank;
        this.auth = auth;
    }

    public String login(String card, String pin) {
        try {
            return auth.login(card, pin);
        } catch (InvalidPinException ex) {
            bank.rejected("Вход", null, null, ex);
            throw ex;
        }
    }

    public void logout(String token) { auth.logout(token); }

    public List<Account> accounts(String token) { return bank.accountsOf(auth.requireOwner(token)); }

    private void own(String token, String accountId, String operation) {
        try {
            String owner = auth.requireOwner(token);
            boolean accessible = bank.accountsOf(owner).stream().anyMatch(account -> account.id().equals(accountId));
            if (!accessible) throw new BankException("Нет доступа к счёту");
        } catch (BankException ex) {
            bank.rejected(operation, null, null, ex);
            throw ex;
        }
    }

    public Transaction deposit(String token, String accountId, BigDecimal amount) {
        own(token, accountId, "Пополнение");
        return bank.deposit(accountId, amount);
    }

    public Transaction withdraw(String token, String accountId, BigDecimal amount) {
        own(token, accountId, "Снятие");
        return bank.withdraw(accountId, amount);
    }

    public Transaction transfer(String token, String from, String to, BigDecimal amount) {
        own(token, from, "Перевод");
        return bank.transfer(from, to, amount);
    }

    public Transaction accrueSavingsInterest(String token, String accountId, int days) {
        own(token, accountId, "Начисление процентов");
        return bank.accrueSavingsInterest(accountId, days);
    }

    public BigDecimal estimateCreditInterest(String token, String accountId, int days) {
        own(token, accountId, "Расчёт процентов");
        try {
            return bank.estimateCreditInterest(accountId, days);
        } catch (BankException | IllegalArgumentException ex) {
            bank.rejected("Расчёт процентов", accountId, null, ex);
            throw ex;
        }
    }

    public List<Transaction> statement(String token, String accountId, Instant start, Instant end) {
        own(token, accountId, "Выписка");
        try {
            return bank.audit().accountStatement(accountId, start, end);
        } catch (BankException ex) {
            bank.rejected("Выписка", accountId, null, ex);
            throw ex;
        }
    }

    public List<Transaction> clientStatement(String token, Instant start, Instant end) {
        try {
            var ids = accounts(token).stream().map(Account::id).collect(java.util.stream.Collectors.toUnmodifiableSet());
            return bank.audit().statement(ids, start, end);
        } catch (BankException ex) {
            bank.rejected("Выписка клиента", null, null, ex);
            throw ex;
        }
    }

    public void rejectConsoleInput(String token, String operation, BankException error) {
        auth.requireOwner(token);
        bank.rejected(operation, null, null, error);
    }
}
