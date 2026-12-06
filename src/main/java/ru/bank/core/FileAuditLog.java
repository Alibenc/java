package ru.bank.core;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.CREATE;
import static java.nio.file.StandardOpenOption.TRUNCATE_EXISTING;
import static java.nio.file.StandardOpenOption.WRITE;

import java.util.Base64;
import java.util.HexFormat;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public final class FileAuditLog extends AuditLog implements AutoCloseable {
    private final Path file;
    private final String header;
    private final FileChannel lockChannel;
    private final FileLock lock;
    private boolean failed;
    private boolean attached;

    public FileAuditLog(Path path, List<Account> openingAccounts) {
        file = path.toAbsolutePath().normalize();
        header = "bank-audit-v1\t" + baselineDigest(openingAccounts);
        try {
            lockChannel = FileChannel.open(file.resolveSibling(file.getFileName() + ".lock"), CREATE, WRITE);
            try {
                lock = lockChannel.tryLock();
                if (lock == null) throw new IOException("Журнал уже открыт");
                for (Transaction entry : read()) super.append(entry);
            } catch (IOException | RuntimeException ex) {
                try { lockChannel.close(); } catch (IOException closeError) { ex.addSuppressed(closeError); }
                throw ex;
            }
        } catch (IOException | RuntimeException ex) {
            throw new AuditStorageException("Не удалось открыть журнал: " + file, ex);
        }
    }

    synchronized void verifyBaseline(List<Account> accounts) {
        if (attached || !lock.isValid()) throw new BankException("Журнал уже используется или закрыт");
        if (!header.equals("bank-audit-v1\t" + baselineDigest(accounts)))
            throw new BankException("Начальные счета отличаются от конфигурации журнала");
        attached = true;
    }

    private static String baselineDigest(List<Account> accounts) {
        StringBuilder baseline = new StringBuilder();
        for (Account account : accounts) {
            baseline.append(encode(account.id())).append('\t').append(encode(account.ownerId()))
                .append('\t').append(account.balance().toPlainString()).append('\t').append(account.type());
            if (account instanceof CheckingAccount checking) baseline.append('\t').append(checking.withdrawalLimit());
            else if (account instanceof SavingsAccount savings) baseline.append('\t').append(savings.annualRate());
            else if (account instanceof CreditAccount credit)
                baseline.append('\t').append(credit.creditLimit()).append('\t').append(credit.annualRate());
            else throw new BankException("Неизвестный тип счёта для файлового журнала");
            baseline.append('\n');
        }
        return digest(baseline.toString());
    }

    private List<Transaction> read() throws IOException {
        String contents;
        try {
            contents = Files.readString(file, UTF_8);
        } catch (NoSuchFileException ex) {
            return List.of();
        }
        int separator = contents.indexOf('\n');
        if (separator < 0) throw new IOException("Повреждён заголовок журнала");
        String payload = contents.substring(separator + 1);
        if (!contents.substring(0, separator).equals(digest(payload)))
            throw new IOException("Контрольная сумма журнала не совпадает");

        List<String> lines = payload.lines().toList();
        if (lines.isEmpty() || !header.equals(lines.get(0)))
            throw new IOException("Несовместимая начальная конфигурация журнала");
        List<Transaction> entries = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            String[] fields = lines.get(i).split("\t", -1);
            if (fields.length != 7 || Long.parseLong(fields[0]) != i)
                throw new IOException("Некорректная запись журнала " + i);
            entries.add(new Transaction(i, Instant.parse(fields[1]), TransactionType.valueOf(fields[2]),
                decode(fields[3]), decode(fields[4]), fields[5].isEmpty() ? null : new BigDecimal(fields[5]),
                decode(fields[6])));
        }
        return entries;
    }

    @Override synchronized void append(Transaction entry) {
        if (failed || !lock.isValid()) throw new AuditStorageException("Журнал недоступен. Перезапустите приложение", null);
        StringBuilder payload = new StringBuilder(header).append('\n');
        for (Transaction previous : snapshot()) writeRow(payload, previous);
        writeRow(payload, entry);
        String body = payload.toString();
        ByteBuffer data = UTF_8.encode(digest(body) + "\n" + body);
        Path temporary = null;
        try {
            temporary = Files.createTempFile(file.getParent(), ".bank-audit-", ".tmp");
            try (FileChannel output = FileChannel.open(temporary, WRITE, TRUNCATE_EXISTING)) {
                while (data.hasRemaining()) output.write(data);
                output.force(true);
            }
            Files.move(temporary, file, ATOMIC_MOVE, REPLACE_EXISTING);
        } catch (IOException | RuntimeException ex) {
            failed = true;
            if (temporary != null) {
                try { Files.deleteIfExists(temporary); } catch (IOException cleanup) { ex.addSuppressed(cleanup); }
            }
            throw new AuditStorageException("Ошибка записи журнала. Перезапустите приложение и проверьте выписку", ex);
        }
        super.append(entry);
    }

    private static void writeRow(StringBuilder output, Transaction entry) {
        output.append(entry.id()).append('\t').append(entry.timestamp()).append('\t').append(entry.type())
            .append('\t').append(encode(entry.fromAccount())).append('\t').append(encode(entry.toAccount()))
            .append('\t').append(entry.amount() == null ? "" : entry.amount().toPlainString())
            .append('\t').append(encode(entry.description())).append('\n');
    }

    private static String encode(String value) {
        return value == null ? "-" : Base64.getEncoder().encodeToString(value.getBytes(UTF_8));
    }

    private static String decode(String value) {
        return value.equals("-") ? null : new String(Base64.getDecoder().decode(value), UTF_8);
    }

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new AssertionError(ex);
        }
    }

    @Override public synchronized void close() {
        try {
            lockChannel.close();
        } catch (IOException ex) {
            throw new AuditStorageException("Не удалось закрыть журнал", ex);
        }
    }
}
