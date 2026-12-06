package ru.bank;

import ru.bank.cli.AtmConsole;
import ru.bank.core.*;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

public final class Main {
    private Main() {}

    public static void main(String[] args) {
        if (args.length > 1) {
            System.err.println("Укажите один путь к файлу журнала");
            System.exit(2);
        }
        Path path = Path.of(args.length == 0 ? "bank-audit.dat" : args[0]);
        List<Account> accounts = List.of(
            new CheckingAccount("ACC-001", "CLIENT-1", Money.of("10000"), Money.of("5000")),
            new SavingsAccount("ACC-002", "CLIENT-1", Money.of("20000"), new BigDecimal("0.08")),
            new CreditAccount("ACC-003", "CLIENT-1", Money.zero(), Money.of("30000"), new BigDecimal("0.20")),
            new CheckingAccount("ACC-004", "CLIENT-2", Money.of("3000"), Money.of("5000")));
        try (FileAuditLog audit = new FileAuditLog(path, accounts)) {
            BankService bank = new BankService(audit, Clock.systemUTC(), accounts);
            AuthService auth = new AuthService();
            auth.register(new BankCard("1111222233334444", "CLIENT-1", "1234"));
            auth.register(new BankCard("5555666677778888", "CLIENT-2", "4321"));
            new AtmConsole(new AtmService(bank, auth)).run();
        } catch (AuditStorageException | BankException ex) {
            System.err.println("Работа банка остановлена: " + ex.getMessage());
            if (ex.getCause() != null) System.err.println(ex.getCause().getMessage());
            System.exit(1);
        }
    }
}
