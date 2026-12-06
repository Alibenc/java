package ru.bank.core;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class AuthService {
    private final Map<String, BankCard> cards = new HashMap<>();
    private final Map<String, BankCard> sessions = new HashMap<>();
    public synchronized void register(BankCard card) {
        if (cards.putIfAbsent(card.number(), card) != null) throw new BankException("Карта уже зарегистрирована");
    }
    public synchronized String login(String cardNumber, String pin) {
        BankCard card = cards.get(cardNumber);
        if (card == null) throw new InvalidPinException();
        try {
            card.authenticate(pin);
        } catch (InvalidPinException ex) {
            if (card.blocked()) sessions.values().removeIf(active -> active == card);
            throw ex;
        }
        String token = UUID.randomUUID().toString();
        sessions.put(token, card);
        return token;
    }
    public synchronized String requireOwner(String session) {
        BankCard card = sessions.get(session);
        if (card == null || card.blocked()) throw new BankException("Необходимо авторизоваться");
        return card.ownerId();
    }
    public synchronized void logout(String session) { sessions.remove(session); }
}
