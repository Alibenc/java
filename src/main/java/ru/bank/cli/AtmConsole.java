package ru.bank.cli;

import ru.bank.core.AtmService;
import ru.bank.core.BankException;
import ru.bank.core.Money;
import ru.bank.core.Transaction;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.DateTimeException;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Scanner;

public final class AtmConsole {
    private final AtmService atm;
    private final Scanner scanner = new Scanner(System.in);

    public AtmConsole(AtmService atm) { this.atm = atm; }

    private String ask(String label) {
        System.out.print(label + ": ");
        return scanner.nextLine().trim();
    }

    public void run() {
        System.out.println("=== Симулятор банка ===");
        System.out.println("Демо-карта: 1111222233334444 / PIN: 1234");
        try {
            while (true) {
                String card = ask("Номер карты (или exit)");
                if (card.equalsIgnoreCase("exit")) return;
                String token;
                try {
                    token = atm.login(card, ask("PIN"));
                } catch (BankException ex) {
                    System.out.println("Ошибка: " + ex.getMessage());
                    continue;
                }
                System.out.println("Вход выполнен");
                try {
                    session(token);
                } finally {
                    atm.logout(token);
                }
            }
        } catch (NoSuchElementException ex) {
            System.out.println("\nВвод завершён");
        }
    }

    private void session(String token) {
        while (true) {
            System.out.println("\n1 Счета | 2 Пополнить | 3 Снять | 4 Перевод | 5 Выписка");
            System.out.println("6 Начислить сберегательные проценты | 7 Рассчитать кредитные проценты | 0 Выход");
            try {
                switch (ask("Действие")) {
                    case "1" -> atm.accounts(token).forEach(a -> System.out.printf("%s | %s | баланс %s | доступно %s%n",
                        a.id(), a.type(), a.balance(), a.availableFunds()));
                    case "2" -> System.out.println("Пополнение выполнено, №" +
                        atm.deposit(token, ask("Счёт"), amount(token, "Пополнение")).id());
                    case "3" -> System.out.println("Снятие выполнено, №" +
                        atm.withdraw(token, ask("Счёт"), amount(token, "Снятие")).id());
                    case "4" -> System.out.println("Перевод выполнен, №" + atm.transfer(token,
                        ask("Счёт отправителя"), ask("Счёт получателя"), amount(token, "Перевод")).id());
                    case "5" -> statement(token);
                    case "6" -> {
                        Transaction entry = atm.accrueSavingsInterest(token, ask("Счёт"), days(token, "Начисление процентов"));
                        System.out.println("Начислено " + entry.amount() + " руб., №" + entry.id());
                    }
                    case "7" -> System.out.println("Проценты по задолженности: " +
                        atm.estimateCreditInterest(token, ask("Счёт"), days(token, "Расчёт процентов")) + " руб.");
                    case "0" -> { return; }
                    default -> System.out.println("Нет такого пункта меню");
                }
            } catch (BankException | IllegalArgumentException ex) {
                System.out.println("Ошибка: " + ex.getMessage());
            }
        }
    }

    private void statement(String token) {
        String account = ask("Счёт (Enter — все ваши счета)");
        Instant from;
        Instant to;
        try {
            LocalDate start = LocalDate.parse(ask("Дата начала (YYYY-MM-DD)"));
            LocalDate end = LocalDate.parse(ask("Дата конца (YYYY-MM-DD)"));
            from = start.atStartOfDay().toInstant(ZoneOffset.UTC);
            to = end.atTime(java.time.LocalTime.MAX).toInstant(ZoneOffset.UTC);
        } catch (DateTimeException ex) {
            throw invalidInput(token, "Выписка", "Укажите существующую дату в формате YYYY-MM-DD");
        }
        List<Transaction> entries = account.isEmpty()
            ? atm.clientStatement(token, from, to) : atm.statement(token, account, from, to);
        if (entries.isEmpty()) System.out.println("За этот период операций нет");
        entries.forEach(System.out::println);
    }

    private BigDecimal amount(String token, String operation) {
        try {
            return Money.of(ask("Сумма (рубли.копейки)"));
        } catch (BankException ex) {
            atm.rejectConsoleInput(token, operation, ex);
            throw ex;
        }
    }

    private int days(String token, String operation) {
        try {
            return Integer.parseInt(ask("Количество дней"));
        } catch (NumberFormatException ex) {
            throw invalidInput(token, operation, "Укажите целое число дней");
        }
    }

    private BankException invalidInput(String token, String operation, String message) {
        BankException error = new BankException(message);
        atm.rejectConsoleInput(token, operation, error);
        return error;
    }
}
