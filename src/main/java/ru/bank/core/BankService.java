package ru.bank.core;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

public final class BankService {
    private final Map<String, Account> accounts = new LinkedHashMap<>();
    private final AuditLog audit;
    private final Clock clock;
    private final boolean fixedAccounts;
    private long nextId = 1;

    public BankService(AuditLog audit, Clock clock) {
        this(audit, clock, List.of());
    }

    public BankService(AuditLog audit, Clock clock, List<Account> openingAccounts) {
        this.audit = Objects.requireNonNull(audit);
        this.clock = Objects.requireNonNull(clock);
        fixedAccounts = audit instanceof FileAuditLog;
        if (audit instanceof FileAuditLog file) file.verifyBaseline(openingAccounts);
        openingAccounts.forEach(this::addAccount);
        for (Transaction transaction : audit.snapshot()) {
            if (transaction.id() != nextId) throw new BankException("Нарушена последовательность журнала");
            if (transaction.type() != TransactionType.REJECTED) {
                Money.positive(transaction.amount());
                Change change = prepare(transaction.type(), transaction.fromAccount(), transaction.toAccount(), transaction.amount());
                change.apply();
            }
            nextId++;
        }
    }

    public synchronized void open(Account account) {
        if (fixedAccounts) throw new BankException("Набор счетов файлового банка задан при запуске");
        addAccount(account);
    }

    private void addAccount(Account account) {
        Objects.requireNonNull(account);
        if (accounts.containsKey(account.id())) throw new BankException("Счёт уже существует");
        account.attachToBank(this);
        accounts.put(account.id(), account);
    }

    public synchronized Account find(String id) {
        Account account = accounts.get(id);
        if (account == null) throw new BankException("Счёт не найден");
        return account;
    }

    public synchronized List<Account> accountsOf(String ownerId) {
        return accounts.values().stream().filter(a -> a.ownerId().equals(ownerId)).toList();
    }

    public synchronized List<Account> allAccounts() { return List.copyOf(accounts.values()); }
    public AuditLog audit() { return audit; }

    public Transaction deposit(String accountId, BigDecimal amount) {
        return execute(TransactionType.DEPOSIT, null, accountId, () -> amount, "Пополнение");
    }

    public Transaction withdraw(String accountId, BigDecimal amount) {
        return execute(TransactionType.WITHDRAWAL, accountId, null, () -> amount, "Снятие");
    }

    public Transaction transfer(String fromId, String toId, BigDecimal amount) {
        return execute(TransactionType.TRANSFER, fromId, toId, () -> amount, "Перевод");
    }

    public Transaction accrueSavingsInterest(String accountId, int days) {
        return execute(TransactionType.INTEREST, null, accountId, () -> {
            Account account = find(accountId);
            if (!(account instanceof SavingsAccount savings))
                throw new BankException("Проценты можно начислить только на сберегательный счёт");
            BigDecimal interest = savings.calculateInterest(days);
            if (interest.signum() == 0) throw new BankException("Сумма процентов за период равна нулю");
            return interest;
        }, "Проценты за " + days + " дн.");
    }

    public synchronized BigDecimal estimateCreditInterest(String id, int days) {
        Account account = find(id);
        if (!(account instanceof CreditAccount credit))
            throw new BankException("Расчёт доступен только для кредитного счёта");
        return credit.calculateInterest(days);
    }

    private synchronized Transaction execute(TransactionType type, String from, String to,
                                              Supplier<BigDecimal> requested, String description) {
        BigDecimal amount = null;
        Change change;
        try {
            amount = Money.positive(requested.get());
            change = prepare(type, from, to, amount);
        } catch (BankException | IllegalArgumentException ex) {
            String account = from == null ? to : from;
            if (!accounts.containsKey(account)) account = null;
            rejected(description, account, amount, ex);
            throw ex;
        }
        Transaction event = append(type, from, to, amount, description);
        change.apply();
        return event;
    }

    private Change prepare(TransactionType type, String from, String to, BigDecimal amount) {
        boolean debit = type == TransactionType.WITHDRAWAL || type == TransactionType.TRANSFER;
        boolean credit = type == TransactionType.DEPOSIT || type == TransactionType.TRANSFER
            || type == TransactionType.INTEREST;
        if ((!debit && from != null) || (!credit && to != null) || (debit && credit && Objects.equals(from, to)))
            throw new BankException("Некорректные реквизиты операции");
        Account source = debit ? find(from) : null;
        Account target = credit ? find(to) : null;
        if (type == TransactionType.INTEREST && !(target instanceof SavingsAccount))
            throw new BankException("Счёт не поддерживает начисление сберегательных процентов");
        BigDecimal sourceBalance = null;
        BigDecimal targetBalance = null;
        if (source != null) {
            source.validateDebit(amount);
            sourceBalance = source.balance().subtract(amount);
        }
        if (target != null) {
            target.validateCredit(amount);
            targetBalance = target.balance().add(amount);
        }
        return new Change(source, sourceBalance, target, targetBalance);
    }

    synchronized void rejected(String operation, String account, BigDecimal amount, RuntimeException error) {
        append(TransactionType.REJECTED, account, null, amount, operation + " — " + error.getMessage());
    }

    private Transaction append(TransactionType type, String from, String to, BigDecimal amount, String description) {
        Transaction entry = new Transaction(nextId, Instant.now(clock), type, from, to, amount, description);
        audit.append(entry);
        nextId++;
        return entry;
    }

    public synchronized BigDecimal totalBalance() {
        return accounts.values().stream().map(Account::balance).reduce(Money.zero(), BigDecimal::add);
    }

    private record Change(Account source, BigDecimal sourceBalance, Account target, BigDecimal targetBalance) {
        void apply() {
            if (source != null) source.applyBalance(sourceBalance);
            if (target != null) target.applyBalance(targetBalance);
        }
    }
}
