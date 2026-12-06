package ru.bank.core;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.time.Clock;
import static org.junit.jupiter.api.Assertions.*;

class AuthServiceTest {
    AuthService auth;
    @BeforeEach void setup() { auth=new AuthService(); auth.register(new BankCard("1111","u","1234")); }
    @Test void login() { assertEquals("u",auth.requireOwner(auth.login("1111","1234"))); }
    @Test void incorrectPin() { assertThrows(InvalidPinException.class,()->auth.login("1111","0000")); }
    @Test void unknownCard() { assertThrows(InvalidPinException.class,()->auth.login("9999","1234")); }
    @Test void cardBlockedAfterThreeAttempts() { for(int i=0;i<3;i++) assertThrows(InvalidPinException.class,()->auth.login("1111","0000")); assertThrows(InvalidPinException.class,()->auth.login("1111","1234")); }
    @Test void logout() { String token=auth.login("1111","1234"); auth.logout(token); assertThrows(BankException.class,()->auth.requireOwner(token)); }
    @Test void noSession() { assertThrows(BankException.class,()->auth.requireOwner("invalid")); }
    @Test void duplicateCardRejected() { assertThrows(BankException.class,()->auth.register(new BankCard("1111","other","1111"))); }
    @Test void ownerIsolation() {
        BankService bank=new BankService(new AuditLog(),Clock.systemUTC());
        bank.open(new CheckingAccount("A","u",Money.of("100"),Money.of("500")));
        bank.open(new CheckingAccount("B","v",Money.of("100"),Money.of("500")));
        AtmService atm=new AtmService(bank,auth); String token=auth.login("1111","1234");
        assertThrows(BankException.class,()->atm.withdraw(token,"B",Money.of("1")));
        assertThrows(BankException.class,()->atm.statement(token,"B",java.time.Instant.EPOCH,java.time.Instant.now()));
        assertEquals(Money.of("100"),bank.find("B").balance());
    }
    @Test void invalidPinFormat() { assertThrows(IllegalArgumentException.class,()->new BankCard("12","u","abcd")); }

    @Test void blockingRevokesExistingSessionAndSuccessfulPinResetsAttempts() {
        assertThrows(InvalidPinException.class, () -> auth.login("1111", "0000"));
        String token = auth.login("1111", "1234");
        for (int attempt = 0; attempt < 2; attempt++)
            assertThrows(InvalidPinException.class, () -> auth.login("1111", "0000"));
        assertEquals("u", auth.requireOwner(token));
        assertThrows(InvalidPinException.class, () -> auth.login("1111", "0000"));
        assertThrows(BankException.class, () -> auth.requireOwner(token));
    }

    @Test void clientStatementDeduplicatesOwnTransfersAndExcludesOtherClients() {
        BankService bank = new BankService(new AuditLog(), Clock.systemUTC());
        bank.open(new CheckingAccount("A", "u", Money.of("100"), Money.of("50")));
        bank.open(new CheckingAccount("B", "u", Money.zero(), Money.of("50")));
        bank.open(new CheckingAccount("C", "v", Money.zero(), Money.of("50")));
        AtmService atm = new AtmService(bank, auth);
        String token = auth.login("1111", "1234");
        Transaction own = atm.transfer(token, "A", "B", Money.of("10"));
        bank.deposit("C", Money.of("1"));
        assertEquals(java.util.List.of(own), atm.clientStatement(token, java.time.Instant.EPOCH, java.time.Instant.now()));
    }

    @Test void atmLogsRefusalsWithoutExposingPinOrForeignAccount() {
        AuditLog log = new AuditLog();
        BankService bank = new BankService(log, Clock.systemUTC());
        bank.open(new CheckingAccount("A", "u", Money.of("100"), Money.of("50")));
        bank.open(new CheckingAccount("B", "v", Money.zero(), Money.of("50")));
        AtmService atm = new AtmService(bank, auth);
        assertThrows(InvalidPinException.class, () -> atm.login("1111", "9876"));
        String token = atm.login("1111", "1234");
        assertThrows(BankException.class, () -> atm.deposit(token, "B", Money.of("1")));
        assertEquals(2, log.snapshot().size());
        for (Transaction entry : log.snapshot()) {
            assertEquals(TransactionType.REJECTED, entry.type());
            assertNull(entry.fromAccount());
            assertNull(entry.toAccount());
            assertFalse(entry.description().contains("9876"));
        }
        atm.transfer(token, "A", "B", Money.of("1"));
        assertEquals(Money.of("1"), bank.find("B").balance());
    }
}
