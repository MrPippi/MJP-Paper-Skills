# Paper Economy Ledger — Code Template

Full, compile-verified source for [`SKILL.md`](SKILL.md). The base package is `com.example.economy`; rename it to your `base_package`. Rules, thread safety and the fallback table are in `SKILL.md`.

## `EconomyResult.java` (api package)

```java
package com.example.economy.api;

/** Ledger operation result. Append-only: new values may only be added at the end. A non-OK result guarantees no balance changed. */
public enum EconomyResult {
    OK,
    INSUFFICIENT,
    NO_ACCOUNT,
    /** Amount <= 0, over the cap, sum overflow, or a transfer to oneself. */
    INVALID_AMOUNT
}
```

## `EconomyApi.java` (api package, JDK types only)

```java
package com.example.economy.api;

import java.util.List;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Economy API for other plugins (obtained through ServicesManager, see paper-service-api).
 *
 * <p>Rules: amounts are long minor units; every method may only be called on the main thread, otherwise it throws {@link IllegalStateException};
 * an unknown currency id throws {@link IllegalArgumentException} (a programming error in the caller, not a game condition).
 * Append-only: new methods go at the end.
 */
public interface EconomyApi {

    boolean hasAccount(UUID account);

    /** Opens an account and grants each currency's starting balance; returns false if it already exists. */
    boolean openAccount(UUID account);

    /** No account -> empty. */
    OptionalLong balance(UUID account, String currency);

    /** Credits the account; amount <= 0 -> INVALID_AMOUNT. note is the caller's self-reported source, stored in the transaction log. */
    EconomyResult deposit(UUID account, String currency, long amount, String note);

    /** Debits the account; insufficient balance -> INSUFFICIENT, balance unchanged. */
    EconomyResult withdraw(UUID account, String currency, long amount, String note);

    EconomyResult transfer(UUID from, UUID to, String currency, long amount, String note);

    /** Plain text (no color codes) full amount, e.g. {@code $ 1,234.50}. */
    String format(String currency, long minor);

    /** Plain text short amount, e.g. {@code $ 1.2k}. */
    String formatShort(String currency, long minor);

    /** Parses player input (supports k/m/b); malformed -> empty. */
    OptionalLong parse(String currency, String text);

    List<String> currencies();
}
```

## `Currency.java`

```java
package com.example.economy.domain;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Currency definition. Amounts are always minor units: decimals = 2 -> 1.00 = 100.
 *
 * @param pattern {@link java.text.DecimalFormat} pattern, used only for thousands grouping; the fraction digits are forced by decimals
 * @param startingBalance in minor units
 */
public record Currency(String id, String symbol, int decimals, String pattern, long startingBalance) {

    public static final int MAX_DECIMALS = 2;
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,16}");

    public Currency {
        if (!ID.matcher(id).matches()) {
            throw new IllegalArgumentException("Invalid currency id: " + id);
        }
        if (symbol.isBlank()) {
            throw new IllegalArgumentException("Currency " + id + " needs a symbol");
        }
        if (decimals < 0 || decimals > MAX_DECIMALS) {
            throw new IllegalArgumentException("decimals must be 0.." + MAX_DECIMALS + ": " + decimals);
        }
        Objects.requireNonNull(pattern, "pattern");
        if (startingBalance < 0 || startingBalance > Money.MAX) {
            throw new IllegalArgumentException("Invalid starting balance for " + id + ": " + startingBalance);
        }
    }

    /** 10^decimals: the divisor that converts minor units to major units. */
    public long scale() {
        long scale = 1L;
        for (int i = 0; i < decimals; i++) {
            scale *= 10L;
        }
        return scale;
    }
}
```

## `Money.java`

```java
package com.example.economy.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.OptionalLong;

/** Minor-unit cap and double-boundary conversion (only for double-based APIs such as Vault). */
public final class Money {

    /** Minor-unit cap: below 2^53, so double can still represent integers exactly up to here. */
    public static final long MAX = 9_000_000_000_000_000L;
    private static final BigDecimal MAX_DECIMAL = BigDecimal.valueOf(MAX);

    private Money() {
    }

    /**
     * Vault double (major units) -> minor units, <b>rounded</b> (half up) to decimals places:
     * {@code 0.1 + 0.2 = 0.30000000000000004} becomes 0.30.
     * Negative, NaN/infinite, or over {@link #MAX} -> empty. Uses BigDecimal, no floating-point multiplication.
     */
    public static OptionalLong toMinor(double major, int decimals) {
        if (!Double.isFinite(major) || major < 0) {
            return OptionalLong.empty();
        }
        BigDecimal minor = BigDecimal.valueOf(major).setScale(decimals, RoundingMode.HALF_UP).movePointRight(decimals);
        if (minor.compareTo(MAX_DECIMAL) > 0) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(minor.longValueExact());
    }

    /** Minor units -> double major units (used only when returning to Vault; no loss within the cap). */
    public static double toMajor(long minor, int decimals) {
        return BigDecimal.valueOf(minor, decimals).doubleValue();
    }

    /** Overflow-safe addition: beyond long or {@link #MAX} -> empty. */
    public static OptionalLong checkedAdd(long a, long b) {
        try {
            long sum = Math.addExact(a, b);
            return sum > MAX ? OptionalLong.empty() : OptionalLong.of(sum);
        } catch (ArithmeticException e) {
            return OptionalLong.empty();
        }
    }
}
```

## `MoneyFormat.java`

```java
package com.example.economy.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Amount display: input is always minor units, output is always plain text (no color codes). Fixed to {@link Locale#ROOT} so the server locale cannot change the decimal separator.
 * Short form uses integer arithmetic, truncates to one decimal (never rounds up) and strips a trailing zero: 1_999 -> 1.9k (not 2k), so the displayed amount is never more than the real one.
 */
public final class MoneyFormat {

    private static final long THOUSAND = 1_000L;
    private static final long MILLION = 1_000_000L;
    private static final long BILLION = 1_000_000_000L;

    private MoneyFormat() {
    }

    /** Thousands grouping + fixed decimals: {@code 1,234.50}. */
    public static String number(long minor, Currency currency) {
        DecimalFormat format = new DecimalFormat(currency.pattern(), DecimalFormatSymbols.getInstance(Locale.ROOT));
        format.setRoundingMode(RoundingMode.UNNECESSARY);
        format.setMinimumFractionDigits(currency.decimals());
        format.setMaximumFractionDigits(currency.decimals());
        return format.format(BigDecimal.valueOf(minor, currency.decimals()));
    }

    /** Symbol + number: {@code $ 1,234.50}. */
    public static String full(long minor, Currency currency) {
        return currency.symbol() + " " + number(minor, currency);
    }

    /** Shortens to k/m/b when the major amount >= 1,000; otherwise same as {@link #number}. */
    public static String shortNumber(long minor, Currency currency) {
        long major = minor / currency.scale();
        if (major < THOUSAND) {
            return number(minor, currency);
        }
        long unit = THOUSAND;
        String suffix = "k";
        if (major >= BILLION) {
            unit = BILLION;
            suffix = "b";
        } else if (major >= MILLION) {
            unit = MILLION;
            suffix = "m";
        }
        long tenths = major * 10 / unit; // major <= 9e15 -> x10 cannot overflow
        long whole = tenths / 10;
        long fraction = tenths % 10;
        return (fraction == 0 ? Long.toString(whole) : whole + "." + fraction) + suffix;
    }

    public static String shortFull(long minor, Currency currency) {
        return currency.symbol() + " " + shortNumber(minor, currency);
    }
}
```

## `AmountParser.java`

```java
package com.example.economy.domain;

import java.math.BigDecimal;
import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Player input -> minor units. Accepts only {@code integer[.fraction][k|m|b]} (case-insensitive):
 * rejects a minus sign, {@code NaN}, {@code Infinity}, scientific notation, thousands commas, extra surrounding characters,
 * fractions finer than the currency ({@code 1.234} for a 2-decimal currency; {@code 1.234567k} still has more than 2 decimals after applying the unit), and values over {@link Money#MAX}.
 * BigDecimal throughout, never via double.
 */
public final class AmountParser {

    private static final int MAX_LENGTH = 32;
    private static final Pattern AMOUNT = Pattern.compile("(\\d{1,16})(?:\\.(\\d{1,12}))?([kKmMbB])?");
    private static final BigDecimal MAX_DECIMAL = BigDecimal.valueOf(Money.MAX);

    private AmountParser() {
    }

    public static OptionalLong parse(String text, int decimals) {
        if (text == null || text.length() > MAX_LENGTH) {
            return OptionalLong.empty();
        }
        Matcher matcher = AMOUNT.matcher(text.trim());
        if (!matcher.matches()) {
            return OptionalLong.empty();
        }
        String fraction = matcher.group(2);
        int shift = decimals + exponent(matcher.group(3));
        if (fraction != null && fraction.length() > shift) {
            return OptionalLong.empty();
        }
        BigDecimal value = new BigDecimal(matcher.group(1) + (fraction == null ? "" : "." + fraction));
        BigDecimal minor = value.movePointRight(shift);
        if (minor.compareTo(MAX_DECIMAL) > 0) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(minor.longValueExact());
    }

    private static int exponent(String suffix) {
        if (suffix == null) {
            return 0;
        }
        return switch (suffix.charAt(0)) {
            case 'k', 'K' -> 3;
            case 'm', 'M' -> 6;
            default -> 9;
        };
    }
}
```

## `Transaction.java`

```java
package com.example.economy.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * An append-only transaction record (the sole evidence of a ledger change).
 *
 * @param at timestamp in milliseconds
 * @param delta signed change (minor units): positive for a credit, negative for a debit
 * @param balanceAfter balance after the change; persistence upserts the balance from it, so one failed write cannot corrupt later balances
 * @param note source description, e.g. {@code pay}, {@code shop:buy}, {@code vault}
 */
public record Transaction(long at, UUID account, String currency, long delta, long balanceAfter, String note) {

    public Transaction {
        Objects.requireNonNull(account, "account");
        if (currency.isBlank()) {
            throw new IllegalArgumentException("currency must not be blank");
        }
        if (delta == 0) {
            throw new IllegalArgumentException("delta must not be zero");
        }
        if (balanceAfter < 0) {
            throw new IllegalArgumentException("balanceAfter must not be negative: " + balanceAfter);
        }
        note = note == null ? "" : note;
    }
}
```

## `Ledger.java`

```java
package com.example.economy.domain;

import com.example.economy.api.EconomyResult;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Pure ledger: no Bukkit types, so it can be tested directly with JUnit. <b>Not thread-safe</b>; the caller (EconomyApiImpl) is responsible for restricting it to the main thread.
 *
 * <p>Each operation: validate -> change balances -> hand this operation's {@link Transaction}s as one batch to the sink (the write-behind queue).
 * Any non-OK result is guaranteed to change no balance and not call the sink.
 */
public final class Ledger {

    private final Map<String, Currency> currencies;
    private final Map<UUID, Map<String, Long>> accounts = new HashMap<>();
    private final LongSupplier clock;
    private final Consumer<List<Transaction>> sink;
    private final Consumer<UUID> opened;

    /** Without an account callback: for tests and for currencies that all start above zero. */
    public Ledger(Collection<Currency> currencies, LongSupplier clock, Consumer<List<Transaction>> sink) {
        this(currencies, clock, sink, account -> { });
    }

    /** @param opened called after an account is opened; a starting balance of 0 produces no transaction, so persistence needs this to know the account */
    public Ledger(Collection<Currency> currencies, LongSupplier clock, Consumer<List<Transaction>> sink, Consumer<UUID> opened) {
        Map<String, Currency> byId = new LinkedHashMap<>();
        for (Currency currency : currencies) {
            if (byId.put(currency.id(), currency) != null) {
                throw new IllegalArgumentException("Duplicate currency id: " + currency.id());
            }
        }
        this.currencies = Map.copyOf(byId);
        this.clock = clock;
        this.sink = sink;
        this.opened = opened;
    }

    public Collection<Currency> currencies() {
        return currencies.values();
    }

    public Optional<Currency> currency(String id) {
        return Optional.ofNullable(currencies.get(id));
    }

    /** Restores balances from persistence at startup (produces no transactions). Currency no longer in config or invalid value -> returns false and skips. */
    public boolean restore(UUID account, String currencyId, long balance) {
        if (!currencies.containsKey(currencyId) || balance < 0 || balance > Money.MAX) {
            return false;
        }
        accounts.computeIfAbsent(account, k -> new HashMap<>()).put(currencyId, balance);
        return true;
    }

    /** Restores an account from persistence at startup, even if it has no balance yet. */
    public void restoreAccount(UUID account) {
        accounts.computeIfAbsent(account, k -> new HashMap<>());
    }

    public boolean hasAccount(UUID account) {
        return accounts.containsKey(account);
    }

    /** Opens an account and produces transactions from each currency's starting balance; returns false if it already exists. */
    public boolean open(UUID account) {
        if (accounts.containsKey(account)) {
            return false;
        }
        Map<String, Long> wallet = new HashMap<>();
        List<Transaction> batch = new ArrayList<>();
        long now = clock.getAsLong();
        for (Currency currency : currencies.values()) {
            wallet.put(currency.id(), currency.startingBalance());
            if (currency.startingBalance() > 0) {
                batch.add(new Transaction(now, account, currency.id(), currency.startingBalance(),
                    currency.startingBalance(), "starting"));
            }
        }
        accounts.put(account, wallet);
        if (!batch.isEmpty()) {
            sink.accept(List.copyOf(batch));
        }
        opened.accept(account);
        return true;
    }

    /** No account -> empty. An unknown currency throws IllegalArgumentException. */
    public OptionalLong balance(UUID account, String currencyId) {
        requireCurrency(currencyId);
        Map<String, Long> wallet = accounts.get(account);
        return wallet == null ? OptionalLong.empty() : OptionalLong.of(wallet.getOrDefault(currencyId, 0L));
    }

    public EconomyResult deposit(UUID account, String currencyId, long amount, String note) {
        requireCurrency(currencyId);
        if (!validAmount(amount)) {
            return EconomyResult.INVALID_AMOUNT;
        }
        Map<String, Long> wallet = accounts.get(account);
        if (wallet == null) {
            return EconomyResult.NO_ACCOUNT;
        }
        OptionalLong next = Money.checkedAdd(wallet.getOrDefault(currencyId, 0L), amount);
        if (next.isEmpty()) {
            return EconomyResult.INVALID_AMOUNT;
        }
        wallet.put(currencyId, next.getAsLong());
        sink.accept(List.of(new Transaction(clock.getAsLong(), account, currencyId, amount, next.getAsLong(), note)));
        return EconomyResult.OK;
    }

    public EconomyResult withdraw(UUID account, String currencyId, long amount, String note) {
        requireCurrency(currencyId);
        if (!validAmount(amount)) {
            return EconomyResult.INVALID_AMOUNT;
        }
        Map<String, Long> wallet = accounts.get(account);
        if (wallet == null) {
            return EconomyResult.NO_ACCOUNT;
        }
        long current = wallet.getOrDefault(currencyId, 0L);
        if (current < amount) {
            return EconomyResult.INSUFFICIENT;
        }
        wallet.put(currencyId, current - amount);
        sink.accept(List.of(new Transaction(clock.getAsLong(), account, currencyId, -amount, current - amount, note)));
        return EconomyResult.OK;
    }

    /** Transfer: both transactions go to the sink in the same batch (persistence puts them in one SQL transaction). Transfer to oneself -> INVALID_AMOUNT. */
    public EconomyResult transfer(UUID from, UUID to, String currencyId, long amount, String note) {
        requireCurrency(currencyId);
        if (!validAmount(amount) || from.equals(to)) {
            return EconomyResult.INVALID_AMOUNT;
        }
        Map<String, Long> source = accounts.get(from);
        Map<String, Long> target = accounts.get(to);
        if (source == null || target == null) {
            return EconomyResult.NO_ACCOUNT;
        }
        long sourceBalance = source.getOrDefault(currencyId, 0L);
        if (sourceBalance < amount) {
            return EconomyResult.INSUFFICIENT;
        }
        OptionalLong targetNext = Money.checkedAdd(target.getOrDefault(currencyId, 0L), amount);
        if (targetNext.isEmpty()) {
            return EconomyResult.INVALID_AMOUNT; // the receiver would overflow: neither side changes
        }
        source.put(currencyId, sourceBalance - amount);
        target.put(currencyId, targetNext.getAsLong());
        long now = clock.getAsLong();
        sink.accept(List.of(
            new Transaction(now, from, currencyId, -amount, sourceBalance - amount, note),
            new Transaction(now, to, currencyId, amount, targetNext.getAsLong(), note)));
        return EconomyResult.OK;
    }

    private static boolean validAmount(long amount) {
        return amount > 0 && amount <= Money.MAX;
    }

    private void requireCurrency(String id) {
        if (!currencies.containsKey(id)) {
            throw new IllegalArgumentException("Unknown currency: " + id);
        }
    }
}
```

## `BalanceView.java`

```java
package com.example.economy.domain;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Read-only copy of the balances that <b>any thread</b> may read (for example Vault consumers on async threads).
 * The main thread keeps it in step with the {@link Ledger} through the same callbacks that feed persistence
 * ({@link #apply}, {@link #open}); it is never the source of truth and has no Bukkit types.
 *
 * <p>Wallets are immutable maps that are replaced as a whole, so a reader sees one account either before or after a change.
 * The two accounts of one transfer can be observed one after the other.
 */
public final class BalanceView {

    private final Map<UUID, Map<String, Long>> wallets = new ConcurrentHashMap<>();

    /** Startup: mirrors {@link Ledger#restore}; call it only when the ledger accepted the balance. */
    public void restore(UUID account, String currencyId, long balance) {
        put(account, currencyId, balance);
    }

    /** The account exists, even if it holds nothing yet (mirrors {@link Ledger#restoreAccount} and the "opened" callback). */
    public void open(UUID account) {
        wallets.putIfAbsent(account, Map.of());
    }

    /** Mirrors the transactions the ledger hands to its sink; every transaction carries the balance after the change. */
    public void apply(List<Transaction> batch) {
        for (Transaction tx : batch) {
            put(tx.account(), tx.currency(), tx.balanceAfter());
        }
    }

    public boolean hasAccount(UUID account) {
        return wallets.containsKey(account);
    }

    /** No account -> empty. An account without an entry for the currency holds 0, like {@link Ledger#balance}. */
    public OptionalLong balance(UUID account, String currencyId) {
        Map<String, Long> wallet = wallets.get(account);
        return wallet == null ? OptionalLong.empty() : OptionalLong.of(wallet.getOrDefault(currencyId, 0L));
    }

    private void put(UUID account, String currencyId, long balance) {
        wallets.compute(account, (key, old) -> {
            Map<String, Long> next = new HashMap<>(old == null ? Map.of() : old);
            next.put(currencyId, balance);
            return Map.copyOf(next);
        });
    }
}
```

## `Escrow.java`

```java
package com.example.economy.domain;

import com.example.economy.api.EconomyResult;

import java.util.UUID;

/**
 * Escrow: first "reserve" the buyer's money (deduct it from the balance), pay the seller only after delivery succeeds, otherwise refund.
 *
 * <p>Invariant: when {@link #trade} returns or throws, the reserved money has either been paid to the seller or refunded to the buyer; it never dangles.
 * If delivery ({@link Delivery}) throws, {@code finally} refunds first and then lets the exception propagate; restoring items is Delivery's own responsibility
 * (see examples.md: restore the items first, then rethrow). <b>Not thread-safe</b>; use it on the same thread as {@link Ledger}.
 */
public final class Escrow {

    /** The delivery action: returns true on successful delivery; returns false when it cannot deliver (out of stock, receiver's inventory full), which refunds; throwing also refunds. */
    @FunctionalInterface
    public interface Delivery {
        boolean deliver();
    }

    public enum Outcome {
        /** Delivered, and the money has been paid to the seller. */
        SETTLED,
        /** Buyer has insufficient balance, no account, or the amount is invalid; no money was reserved (see {@code funds} for the reason). */
        NOT_RESERVED,
        /** Delivery returned false: fully refunded. */
        DECLINED,
        /** Delivered but the seller cannot receive the payment (e.g. balance overflow): fully refunded, and the caller must restore the items already handed over. */
        SETTLEMENT_FAILED
    }

    public record TradeResult(Outcome outcome, EconomyResult funds) {
    }

    /** A reserved sum. Only one of settle and refund can succeed; afterwards the hold is dead. */
    public static final class Hold {

        private final Ledger ledger;
        private final UUID payer;
        private final String currency;
        private final long amount;
        private final String note;
        private final EconomyResult reserved;
        private boolean open;

        private Hold(Ledger ledger, UUID payer, String currency, long amount, String note) {
            this.ledger = ledger;
            this.payer = payer;
            this.currency = currency;
            this.amount = amount;
            this.note = note;
            this.reserved = ledger.withdraw(payer, currency, amount, note + ":reserve");
            this.open = reserved == EconomyResult.OK;
        }

        /** Result of the reservation; non-OK means no money was deducted, and the Hold starts out closed. */
        public EconomyResult reserved() {
            return reserved;
        }

        public boolean isOpen() {
            return open;
        }

        /** Pays the payee. On failure (non-OK) the reservation remains and the caller should follow with {@link #refund()}. */
        public EconomyResult settle(UUID payee) {
            if (!open) {
                throw new IllegalStateException("Escrow hold is not open");
            }
            EconomyResult result = ledger.deposit(payee, currency, amount, note + ":settle");
            if (result == EconomyResult.OK) {
                open = false;
            }
            return result;
        }

        /** Refunds the payer; does nothing if already settled, already refunded, or the reservation never succeeded. */
        public void refund() {
            if (!open) {
                return;
            }
            EconomyResult result = ledger.deposit(payer, currency, amount, note + ":refund");
            if (result != EconomyResult.OK) {
                // Should be impossible (adding back money just deducted cannot overflow); if it happens, admins must be able to reconcile
                throw new IllegalStateException("Escrow refund failed (" + result + "): payer=" + payer
                    + " currency=" + currency + " amount=" + amount + " note=" + note);
            }
            open = false;
        }
    }

    private final Ledger ledger;

    public Escrow(Ledger ledger) {
        this.ledger = ledger;
    }

    /** Reserves funds. In a custom flow, once you hold the Hold you must put settle/refund inside try/finally. */
    public Hold reserve(UUID payer, String currency, long amount, String note) {
        return new Hold(ledger, payer, currency, amount, note);
    }

    /** Reserve -> deliver -> settle or refund; leaving by any path never leaves money dangling. */
    public TradeResult trade(UUID buyer, UUID seller, String currency, long price, String note, Delivery delivery) {
        Hold hold = reserve(buyer, currency, price, note);
        if (!hold.isOpen()) {
            return new TradeResult(Outcome.NOT_RESERVED, hold.reserved());
        }
        RuntimeException failure = null;
        try {
            if (!delivery.deliver()) {
                return new TradeResult(Outcome.DECLINED, EconomyResult.OK);
            }
            EconomyResult paid = hold.settle(seller);
            return paid == EconomyResult.OK
                ? new TradeResult(Outcome.SETTLED, EconomyResult.OK)
                : new TradeResult(Outcome.SETTLEMENT_FAILED, paid);
        } catch (RuntimeException e) {
            failure = e;
            throw e;
        } finally {
            refundIfOpen(hold, failure);
        }
    }

    private static void refundIfOpen(Hold hold, RuntimeException failure) {
        if (!hold.isOpen()) {
            return;
        }
        try {
            hold.refund();
        } catch (RuntimeException refundFailure) {
            if (failure == null) {
                throw refundFailure;
            }
            failure.addSuppressed(refundFailure);
        }
    }
}
```

## `LedgerStore.java`

```java
package com.example.economy.storage;

import com.example.economy.domain.Transaction;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Persistence interface. {@link SqliteLedgerStore} is the one the plugin uses; {@link InMemoryLedgerStore} keeps nothing across restarts.
 * To back it with another database, {@code apply} must write the transaction records and the new balances in one database transaction.
 */
public interface LedgerStore {

    /** Called once at startup (may block): account -> (currency -> minor-unit balance). Includes accounts without any balance yet (empty map). */
    Map<UUID, Map<String, Long>> loadBalances();

    /** Records that the account exists, even if it never held money. Idempotent; called on the writer thread. */
    void openAccount(UUID account);

    /** Writes a batch of transactions and updates balances. Called only on the {@link WriteBehindQueue} writer thread; may block. */
    void apply(List<Transaction> batch);

    /** Releases the database; called after the write queue has drained. */
    default void close() {
    }
}
```

## `SqliteLedgerStore.java`

```java
package com.example.economy.storage;

import com.example.economy.domain.Transaction;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * SQLite persistence: accounts, current balances and the append-only transaction log. Each batch is one SQL transaction, so a
 * transfer is never half-written. Needs {@code org.xerial:sqlite-jdbc} at runtime ({@code libraries:} in plugin.yml).
 *
 * <p>One connection shared by the startup load (main thread) and the writer thread, so every method is {@code synchronized}.
 * For schema upgrades beyond version 1 use the ordered migrations of paper-sqlite-repository.
 */
public final class SqliteLedgerStore implements LedgerStore {

    private static final int SCHEMA_VERSION = 1;
    private static final String[] SCHEMA = {
        "CREATE TABLE accounts (account TEXT PRIMARY KEY)",
        """
        CREATE TABLE balances (
            account  TEXT NOT NULL REFERENCES accounts (account),
            currency TEXT NOT NULL,
            balance  INTEGER NOT NULL CHECK (balance >= 0),
            PRIMARY KEY (account, currency)
        )
        """,
        """
        CREATE TABLE transactions (
            id            INTEGER PRIMARY KEY AUTOINCREMENT,
            at            INTEGER NOT NULL,
            account       TEXT NOT NULL,
            currency      TEXT NOT NULL,
            delta         INTEGER NOT NULL,
            balance_after INTEGER NOT NULL,
            note          TEXT NOT NULL
        )
        """,
        "CREATE INDEX transactions_by_account ON transactions (account, at)"
    };

    private static final String INSERT_ACCOUNT = "INSERT INTO accounts (account) VALUES (?) ON CONFLICT DO NOTHING";
    private static final String INSERT_TRANSACTION =
        "INSERT INTO transactions (at, account, currency, delta, balance_after, note) VALUES (?, ?, ?, ?, ?, ?)";
    private static final String UPSERT_BALANCE = """
        INSERT INTO balances (account, currency, balance) VALUES (?, ?, ?)
        ON CONFLICT (account, currency) DO UPDATE SET balance = excluded.balance
        """;

    private final Connection connection;

    private SqliteLedgerStore(Connection connection) {
        this.connection = connection;
    }

    /** Opens or creates the database. Blocks; call once in onEnable. Throws IllegalStateException when it cannot be used. */
    public static SqliteLedgerStore open(Path file) {
        Connection connection = null;
        try {
            Path absolute = file.toAbsolutePath();
            Files.createDirectories(absolute.getParent());
            Class.forName("org.sqlite.JDBC");
            connection = DriverManager.getConnection("jdbc:sqlite:" + absolute);
            try (Statement stmt = connection.createStatement()) {
                stmt.execute("PRAGMA journal_mode=WAL");
                stmt.execute("PRAGMA busy_timeout=3000");
                stmt.execute("PRAGMA foreign_keys=ON");
            }
            createSchema(connection);
            return new SqliteLedgerStore(connection);
        } catch (ClassNotFoundException | IOException | SQLException e) {
            closeAfterFailure(connection, e);
            throw new IllegalStateException("Cannot open the ledger database " + file, e);
        }
    }

    private static void createSchema(Connection connection) throws SQLException {
        int version;
        try (Statement stmt = connection.createStatement(); ResultSet rs = stmt.executeQuery("PRAGMA user_version")) {
            version = rs.next() ? rs.getInt(1) : 0;
        }
        if (version > SCHEMA_VERSION) {
            throw new SQLException("Ledger schema version " + version + " is newer than this plugin supports (" + SCHEMA_VERSION + ")");
        }
        if (version == SCHEMA_VERSION) {
            return;
        }
        inTransaction(connection, () -> {
            try (Statement stmt = connection.createStatement()) {
                for (String sql : SCHEMA) {
                    stmt.executeUpdate(sql);
                }
                stmt.executeUpdate("PRAGMA user_version = " + SCHEMA_VERSION);
            }
        });
    }

    @Override
    public synchronized Map<UUID, Map<String, Long>> loadBalances() {
        String sql = """
            SELECT a.account, b.currency, b.balance
            FROM accounts a LEFT JOIN balances b ON b.account = a.account
            """;
        Map<UUID, Map<String, Long>> result = new HashMap<>();
        try (Statement stmt = connection.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                Map<String, Long> wallet = result.computeIfAbsent(UUID.fromString(rs.getString(1)), k -> new HashMap<>());
                String currency = rs.getString(2);
                if (currency != null) {                  // null: an account without any balance row yet
                    wallet.put(currency, rs.getLong(3));
                }
            }
            return result;
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot load balances", e);
        }
    }

    @Override
    public synchronized void openAccount(UUID account) {
        try (PreparedStatement insert = connection.prepareStatement(INSERT_ACCOUNT)) {
            insert.setString(1, account.toString());
            insert.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot save account " + account, e);
        }
    }

    @Override
    public synchronized void apply(List<Transaction> batch) {
        try {
            inTransaction(connection, () -> {
                try (PreparedStatement account = connection.prepareStatement(INSERT_ACCOUNT);
                     PreparedStatement log = connection.prepareStatement(INSERT_TRANSACTION);
                     PreparedStatement balance = connection.prepareStatement(UPSERT_BALANCE)) {
                    for (Transaction tx : batch) {
                        String id = tx.account().toString();
                        account.setString(1, id);
                        account.executeUpdate();
                        log.setLong(1, tx.at());
                        log.setString(2, id);
                        log.setString(3, tx.currency());
                        log.setLong(4, tx.delta());
                        log.setLong(5, tx.balanceAfter());
                        log.setString(6, tx.note());
                        log.executeUpdate();
                        balance.setString(1, id);
                        balance.setString(2, tx.currency());
                        balance.setLong(3, tx.balanceAfter());
                        balance.executeUpdate();
                    }
                }
            });
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot save " + batch.size() + " transaction(s)", e);
        }
    }

    /** Call after the write queue has drained. */
    @Override
    public synchronized void close() {
        try {
            connection.close();
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot close the ledger database", e);
        }
    }

    @FunctionalInterface
    private interface SqlWork {
        void run() throws SQLException;
    }

    /** Commits everything or nothing. */
    private static void inTransaction(Connection connection, SqlWork work) throws SQLException {
        connection.setAutoCommit(false);
        try {
            work.run();
            connection.commit();
        } catch (SQLException | RuntimeException e) {
            try {
                connection.rollback();
            } catch (SQLException rollbackFailure) {
                e.addSuppressed(rollbackFailure);
            }
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    private static void closeAfterFailure(Connection connection, Exception failure) {
        if (connection == null) {
            return;
        }
        try {
            connection.close();
        } catch (SQLException e) {
            failure.addSuppressed(e);
        }
    }
}
```

## `InMemoryLedgerStore.java`

```java
package com.example.economy.storage;

import com.example.economy.domain.Transaction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** In-memory persistence, for JUnit only: every balance is gone after a restart. Methods are synchronized (the writer thread and the test thread share it). */
public final class InMemoryLedgerStore implements LedgerStore {

    private final Map<UUID, Map<String, Long>> balances = new HashMap<>();
    private final List<Transaction> log = new ArrayList<>();

    @Override
    public synchronized Map<UUID, Map<String, Long>> loadBalances() {
        Map<UUID, Map<String, Long>> copy = new HashMap<>();
        balances.forEach((account, wallet) -> copy.put(account, new HashMap<>(wallet)));
        return copy;
    }

    @Override
    public synchronized void openAccount(UUID account) {
        balances.computeIfAbsent(account, k -> new HashMap<>());
    }

    @Override
    public synchronized void apply(List<Transaction> batch) {
        for (Transaction tx : batch) {
            log.add(tx);
            balances.computeIfAbsent(tx.account(), k -> new HashMap<>()).put(tx.currency(), tx.balanceAfter());
        }
    }

    /** Append-only copy of the records (for tests). */
    public synchronized List<Transaction> log() {
        return List.copyOf(log);
    }
}
```

## `WriteBehindQueue.java`

```java
package com.example.economy.storage;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Single-thread write queue: writes land in submission order (do not use Bukkit's async pool, since a pool can reorder two writes).
 *
 * <p>A write that fails is <b>not dropped</b>: it stays at the head of the queue together with everything submitted after it,
 * and is retried every {@value #RETRY_DELAY_SECONDS} seconds and whenever a new write arrives, always in the original order.
 * Memory is never rolled back; each transaction carries the absolute balance, so a retried write brings the database up to date.
 * Failures are logged at most once per {@value #LOG_INTERVAL_MILLIS} ms, with a count of the ones that were not logged.
 * A write that can never succeed (for example a full disk) blocks the writes behind it and the queue grows until it is fixed.
 * {@link #close} makes one last attempt on the calling thread and logs whatever could not be written.
 */
public final class WriteBehindQueue {

    private static final long RETRY_DELAY_SECONDS = 5L;
    private static final long LOG_INTERVAL_MILLIS = 30_000L;
    private static final int MAX_LOST_LISTED = 20;

    private record Write(String description, Runnable action) {
    }

    private final ScheduledThreadPoolExecutor worker;
    private final Logger log;
    private final Object lock = new Object();
    private final Deque<Write> pending = new ArrayDeque<>();   // guarded by lock; only the writer (or close) removes the head

    // used by the writer thread only (and by close() after the writer has stopped)
    private long lastFailureLoggedAt;
    private int unloggedFailures;
    private boolean retryScheduled;

    public WriteBehindQueue(Logger log, String threadName) {
        this.log = log;
        this.worker = new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, threadName);
            thread.setDaemon(true);
            return thread;
        });
        this.worker.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);   // a pending retry must not delay shutdown
    }

    /** The description must contain the uuid and amount, so admins can reconcile when a write is reported as lost. */
    public void submit(String description, Runnable write) {
        synchronized (lock) {
            pending.addLast(new Write(description, write));
        }
        try {
            worker.execute(this::drain);
        } catch (RejectedExecutionException e) {
            log.log(Level.SEVERE, "Plugin is shutting down; write is queued but may not be written: " + description, e);
        }
    }

    /** Writer thread: write from the head until the queue is empty or a write fails. */
    private void drain() {
        while (true) {
            Write next;
            synchronized (lock) {
                next = pending.peekFirst();
            }
            if (next == null) {
                return;
            }
            try {
                next.action().run();
            } catch (RuntimeException e) {
                reportFailure(next, e);
                scheduleRetry();
                return;                                   // keep the failed write and everything behind it, in order
            }
            synchronized (lock) {
                pending.pollFirst();
            }
        }
    }

    private void reportFailure(Write failed, RuntimeException cause) {
        long now = System.currentTimeMillis();
        if (now - lastFailureLoggedAt < LOG_INTERVAL_MILLIS) {
            unloggedFailures++;
            return;
        }
        int waiting;
        synchronized (lock) {
            waiting = pending.size();
        }
        log.log(Level.SEVERE, "Ledger write failed: " + failed.description() + ". " + waiting
            + " write(s) are waiting and will be retried in order (" + unloggedFailures
            + " more failure(s) since the last message were not logged). Memory is ahead of the database until a retry succeeds.", cause);
        lastFailureLoggedAt = now;
        unloggedFailures = 0;
    }

    private void scheduleRetry() {
        if (retryScheduled) {
            return;
        }
        retryScheduled = true;
        try {
            worker.schedule(() -> {
                retryScheduled = false;
                drain();
            }, RETRY_DELAY_SECONDS, TimeUnit.SECONDS);
        } catch (RejectedExecutionException e) {
            retryScheduled = false;                      // shutting down: close() makes the last attempt
        }
    }

    /** Synchronous drain. Call only in onDisable - the scheduler no longer accepts tasks then, so an async save would never run. */
    public void close(long timeoutSeconds) {
        worker.shutdown();
        boolean stopped = false;
        try {
            stopped = worker.awaitTermination(timeoutSeconds, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (!stopped) {
            worker.shutdownNow();
            log.severe("Write queue did not stop within " + timeoutSeconds + "s; unwritten changes: " + describePending());
            return;                                       // the writer may still be running: do not touch the store from here
        }
        drain();                                          // last attempt on the calling thread for anything a failure left behind
        String lost = describePending();
        if (!lost.isEmpty()) {
            log.severe("These changes could not be written to the database and are lost: " + lost);
        }
    }

    private String describePending() {
        List<Write> unwritten;
        synchronized (lock) {
            unwritten = List.copyOf(pending);
        }
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < unwritten.size() && i < MAX_LOST_LISTED; i++) {
            text.append(i == 0 ? "" : "; ").append(unwritten.get(i).description());
        }
        if (unwritten.size() > MAX_LOST_LISTED) {
            text.append("; and ").append(unwritten.size() - MAX_LOST_LISTED).append(" more");
        }
        return text.toString();
    }
}
```

## `EconomyApiImpl.java`

```java
package com.example.economy;

import com.example.economy.api.EconomyApi;
import com.example.economy.api.EconomyResult;
import com.example.economy.domain.AmountParser;
import com.example.economy.domain.Currency;
import com.example.economy.domain.Ledger;
import com.example.economy.domain.MoneyFormat;
import org.bukkit.Server;

import java.util.List;
import java.util.OptionalLong;
import java.util.UUID;

/** Implementation of {@link EconomyApi}: only responsible for "main thread only" and mapping the currency id to a {@link Currency}; everything else is delegated to {@link Ledger}. */
final class EconomyApiImpl implements EconomyApi {

    private final Ledger ledger;
    private final Server server;

    EconomyApiImpl(Ledger ledger, Server server) {
        this.ledger = ledger;
        this.server = server;
    }

    @Override
    public boolean hasAccount(UUID account) {
        requireMainThread();
        return ledger.hasAccount(account);
    }

    @Override
    public boolean openAccount(UUID account) {
        requireMainThread();
        return ledger.open(account);
    }

    @Override
    public OptionalLong balance(UUID account, String currency) {
        requireMainThread();
        return ledger.balance(account, currency);
    }

    @Override
    public EconomyResult deposit(UUID account, String currency, long amount, String note) {
        requireMainThread();
        return ledger.deposit(account, currency, amount, note);
    }

    @Override
    public EconomyResult withdraw(UUID account, String currency, long amount, String note) {
        requireMainThread();
        return ledger.withdraw(account, currency, amount, note);
    }

    @Override
    public EconomyResult transfer(UUID from, UUID to, String currency, long amount, String note) {
        requireMainThread();
        return ledger.transfer(from, to, currency, amount, note);
    }

    @Override
    public String format(String currency, long minor) {
        return MoneyFormat.full(minor, require(currency));
    }

    @Override
    public String formatShort(String currency, long minor) {
        return MoneyFormat.shortFull(minor, require(currency));
    }

    @Override
    public OptionalLong parse(String currency, String text) {
        return AmountParser.parse(text, require(currency).decimals());
    }

    @Override
    public List<String> currencies() {
        return ledger.currencies().stream().map(Currency::id).toList();
    }

    private Currency require(String id) {
        return ledger.currency(id).orElseThrow(() -> new IllegalArgumentException("Unknown currency: " + id));
    }

    private void requireMainThread() {
        if (!server.isPrimaryThread()) {
            throw new IllegalStateException("EconomyApi must be called on the main thread");
        }
    }
}
```

## `VaultEconomyProvider.java` (optional, constructed only by `VaultHook`)

> **Color code warning**: other providers' `Economy.format()` often returns legacy color-code strings containing `§` or `&`. When consuming Vault, do not put it into MiniMessage (the color codes would show as plain text); convert it to a `Component` with `LegacyComponentSerializer`, or use the plain text from `EconomyApi.format` instead. This provider returns plain text, but consumers must still assume any provider may contain color codes.
>
> **double warning**: the Vault API has only `double` and a single currency. Every `double` goes through `Money.toMinor`, rounded to the currency's decimals; the legacy name-based methods can only resolve players "the server has seen before" (`getOfflinePlayerIfCached`, which issues no Mojang lookup). `AbstractEconomy` converts the `OfflinePlayer` variants into name variants, so all `OfflinePlayer` variants are overridden below to use the UUID path.

```java
package com.example.economy.vault;

import com.example.economy.api.EconomyApi;
import com.example.economy.api.EconomyResult;
import com.example.economy.domain.BalanceView;
import com.example.economy.domain.Currency;
import com.example.economy.domain.Money;
import net.milkbowl.vault.economy.AbstractEconomy;
import net.milkbowl.vault.economy.EconomyResponse;
import net.milkbowl.vault.economy.EconomyResponse.ResponseType;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;

import java.util.List;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Vault economy service. Vault consumers may call it from any thread, so:
 * <ul>
 *   <li>reads ({@code getBalance}, {@code has}, {@code hasAccount}, {@code format}) work on every thread: balances come from the
 *       {@link BalanceView}, which the main thread keeps in step with the ledger;</li>
 *   <li>writes ({@code depositPlayer}, {@code withdrawPlayer}, {@code createPlayerAccount}) are executed only on the main thread;
 *       on any other thread they return a FAILURE response (or {@code false}) with a message and never throw.</li>
 * </ul>
 * Banks are not supported; the world parameter is ignored.
 */
@SuppressWarnings("deprecation")
public final class VaultEconomyProvider extends AbstractEconomy {

    private static final String PROVIDER_NAME = "Economy";
    private static final String NO_ACCOUNT = "No such account";
    private static final String OFF_THREAD = "Economy changes are only allowed on the main server thread";

    private final EconomyApi api;
    private final Currency currency;
    private final Server server;
    private final BalanceView view;

    public VaultEconomyProvider(EconomyApi api, Currency currency, Server server, BalanceView view) {
        this.api = api;
        this.currency = currency;
        this.server = server;
        this.view = view;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public String getName() {
        return PROVIDER_NAME;
    }

    @Override
    public boolean hasBankSupport() {
        return false;
    }

    @Override
    public int fractionalDigits() {
        return currency.decimals();
    }

    /** Plain text (no color codes). */
    @Override
    public String format(double amount) {
        OptionalLong minor = Money.toMinor(amount, currency.decimals());
        return minor.isPresent() ? api.format(currency.id(), minor.getAsLong()) : amount + " " + currency.symbol();
    }

    @Override
    public String currencyNamePlural() {
        return currency.symbol();
    }

    @Override
    public String currencyNameSingular() {
        return currency.symbol();
    }

    // ---- Accounts ----

    @Override
    public boolean hasAccount(OfflinePlayer player) {
        return view.hasAccount(player.getUniqueId());
    }

    @Override
    public boolean hasAccount(OfflinePlayer player, String worldName) {
        return hasAccount(player);
    }

    @Override
    public boolean hasAccount(String playerName) {
        OfflinePlayer player = cached(playerName);
        return player != null && hasAccount(player);
    }

    @Override
    public boolean hasAccount(String playerName, String worldName) {
        return hasAccount(playerName);
    }

    @Override
    public boolean createPlayerAccount(OfflinePlayer player) {
        return server.isPrimaryThread() && api.openAccount(player.getUniqueId());   // off the main thread: not created
    }

    @Override
    public boolean createPlayerAccount(OfflinePlayer player, String worldName) {
        return createPlayerAccount(player);
    }

    @Override
    public boolean createPlayerAccount(String playerName) {
        OfflinePlayer player = cached(playerName);
        return player != null && createPlayerAccount(player);
    }

    @Override
    public boolean createPlayerAccount(String playerName, String worldName) {
        return createPlayerAccount(playerName);
    }

    // ---- Balances ----

    @Override
    public double getBalance(OfflinePlayer player) {
        return Money.toMajor(balanceOf(player.getUniqueId()), currency.decimals());
    }

    @Override
    public double getBalance(OfflinePlayer player, String world) {
        return getBalance(player);
    }

    @Override
    public double getBalance(String playerName) {
        OfflinePlayer player = cached(playerName);
        return player == null ? 0.0 : getBalance(player);
    }

    @Override
    public double getBalance(String playerName, String world) {
        return getBalance(playerName);
    }

    @Override
    public boolean has(OfflinePlayer player, double amount) {
        OptionalLong minor = Money.toMinor(amount, currency.decimals());
        return minor.isPresent() && balanceOf(player.getUniqueId()) >= minor.getAsLong();
    }

    @Override
    public boolean has(OfflinePlayer player, String worldName, double amount) {
        return has(player, amount);
    }

    @Override
    public boolean has(String playerName, double amount) {
        OfflinePlayer player = cached(playerName);
        return player != null && has(player, amount);
    }

    @Override
    public boolean has(String playerName, String worldName, double amount) {
        return has(playerName, amount);
    }

    // ---- Deposit / withdraw ----

    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, double amount) {
        return change(player.getUniqueId(), amount, false);
    }

    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, String worldName, double amount) {
        return withdrawPlayer(player, amount);
    }

    @Override
    public EconomyResponse withdrawPlayer(String playerName, double amount) {
        OfflinePlayer player = cached(playerName);
        return player == null ? failure(amount, 0L, NO_ACCOUNT) : withdrawPlayer(player, amount);
    }

    @Override
    public EconomyResponse withdrawPlayer(String playerName, String worldName, double amount) {
        return withdrawPlayer(playerName, amount);
    }

    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, double amount) {
        return change(player.getUniqueId(), amount, true);
    }

    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, String worldName, double amount) {
        return depositPlayer(player, amount);
    }

    @Override
    public EconomyResponse depositPlayer(String playerName, double amount) {
        OfflinePlayer player = cached(playerName);
        return player == null ? failure(amount, 0L, NO_ACCOUNT) : depositPlayer(player, amount);
    }

    @Override
    public EconomyResponse depositPlayer(String playerName, String worldName, double amount) {
        return depositPlayer(playerName, amount);
    }

    private long balanceOf(UUID who) {
        return view.balance(who, currency.id()).orElse(0L);
    }

    private EconomyResponse change(UUID who, double raw, boolean deposit) {
        long before = balanceOf(who);
        if (!server.isPrimaryThread()) {
            return failure(raw, before, OFF_THREAD);   // a refusal the caller can handle, not an exception in third-party code
        }
        OptionalLong amount = Money.toMinor(raw, currency.decimals());
        if (amount.isEmpty()) {
            return failure(raw, before, "Invalid amount");
        }
        if (amount.getAsLong() == 0L) { // some plugins query with 0: treat as a successful no-op
            return new EconomyResponse(raw, Money.toMajor(before, currency.decimals()), ResponseType.SUCCESS, "");
        }
        EconomyResult result = deposit
            ? api.deposit(who, currency.id(), amount.getAsLong(), "vault")
            : api.withdraw(who, currency.id(), amount.getAsLong(), "vault");
        long after = balanceOf(who);
        return switch (result) {
            case OK -> new EconomyResponse(raw, Money.toMajor(after, currency.decimals()), ResponseType.SUCCESS, "");
            case NO_ACCOUNT -> failure(raw, before, NO_ACCOUNT);
            case INSUFFICIENT -> failure(raw, before, "Insufficient funds");
            case INVALID_AMOUNT -> failure(raw, before, "Invalid amount");
        };
    }

    private EconomyResponse failure(double amount, long balanceMinor, String message) {
        return new EconomyResponse(amount, Money.toMajor(balanceMinor, currency.decimals()), ResponseType.FAILURE, message);
    }

    /** Only recognizes names the server has seen (cache); never triggers a Mojang lookup; returns null if unseen. */
    private OfflinePlayer cached(String name) {
        return server.getOfflinePlayerIfCached(name);
    }

    // ---- Banks: unsupported ----

    private static EconomyResponse notImplemented() {
        return new EconomyResponse(0, 0, ResponseType.NOT_IMPLEMENTED, "Banks are not supported");
    }

    @Override
    public EconomyResponse createBank(String name, String player) {
        return notImplemented();
    }

    @Override
    public EconomyResponse deleteBank(String name) {
        return notImplemented();
    }

    @Override
    public EconomyResponse bankBalance(String name) {
        return notImplemented();
    }

    @Override
    public EconomyResponse bankHas(String name, double amount) {
        return notImplemented();
    }

    @Override
    public EconomyResponse bankWithdraw(String name, double amount) {
        return notImplemented();
    }

    @Override
    public EconomyResponse bankDeposit(String name, double amount) {
        return notImplemented();
    }

    @Override
    public EconomyResponse isBankOwner(String name, String playerName) {
        return notImplemented();
    }

    @Override
    public EconomyResponse isBankMember(String name, String playerName) {
        return notImplemented();
    }

    @Override
    public List<String> getBanks() {
        return List.of();
    }
}
```

## `VaultHook.java` (isolated entry point)

```java
package com.example.economy.vault;

import com.example.economy.api.EconomyApi;
import com.example.economy.domain.BalanceView;
import com.example.economy.domain.Currency;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Call only when the Vault plugin is present (the caller first checks {@code isPluginEnabled("Vault")}):
 * this class and {@link VaultEconomyProvider} both reference net.milkbowl, so loading without Vault causes NoClassDefFoundError.
 * See paper-softdepend-hook for the isolation rules.
 */
public final class VaultHook {

    private VaultHook() {
    }

    /**
     * Registers the provider. The default priority is {@code Normal} (set by {@code vault-priority} in config.yml): when several economy
     * plugins are installed the admin decides which one wins, and this plugin does not silently override another one.
     * {@code unregisterAll(plugin)} removes the registration in one call.
     */
    public static void register(JavaPlugin plugin, EconomyApi api, Currency vaultCurrency, BalanceView view, ServicePriority priority) {
        plugin.getServer().getServicesManager().register(
            Economy.class,
            new VaultEconomyProvider(api, vaultCurrency, plugin.getServer(), view),
            plugin,
            priority);
    }
}
```

## `EconomyPlugin.java` (wiring)

```java
package com.example.economy;

import com.example.economy.api.EconomyApi;
import com.example.economy.domain.AmountParser;
import com.example.economy.domain.BalanceView;
import com.example.economy.domain.Currency;
import com.example.economy.domain.Ledger;
import com.example.economy.domain.Transaction;
import com.example.economy.storage.LedgerStore;
import com.example.economy.storage.SqliteLedgerStore;
import com.example.economy.storage.WriteBehindQueue;
import com.example.economy.vault.VaultHook;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.logging.Level;

public final class EconomyPlugin extends JavaPlugin implements Listener {

    private static final long DRAIN_TIMEOUT_SECONDS = 10L;

    private LedgerStore store;
    private WriteBehindQueue queue;
    private EconomyApi api;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        try {
            start();
        } catch (RuntimeException e) {
            getLogger().log(Level.SEVERE, "Economy failed to start; disabling.", e);
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    private void start() {
        List<Currency> currencies = readCurrencies(getConfig().getConfigurationSection("currencies"));
        String vaultId = getConfig().getString("vault-currency", "");

        store = SqliteLedgerStore.open(getDataFolder().toPath().resolve("ledger.db"));
        queue = new WriteBehindQueue(getLogger(), "Economy-writer");

        // Thread-safe read copy for Vault consumers on other threads; the ledger's callbacks (main thread) keep it current
        BalanceView view = new BalanceView();
        Ledger ledger = new Ledger(currencies, System::currentTimeMillis, batch -> {
            view.apply(batch);
            Transaction first = batch.get(0);
            queue.submit("tx " + first.account() + " " + first.currency() + " " + first.delta(),
                () -> store.apply(batch));
        }, account -> {
            view.open(account);
            queue.submit("open " + account, () -> store.openAccount(account));
        });
        store.loadBalances().forEach((account, wallet) -> {
            ledger.restoreAccount(account);
            view.open(account);
            wallet.forEach((currency, balance) -> {
                if (ledger.restore(account, currency, balance)) {
                    view.restore(account, currency, balance);
                } else {
                    getLogger().warning("Skipped balance of " + account + " in unknown currency " + currency);
                }
            });
        });

        api = new EconomyApiImpl(ledger, getServer());
        getServer().getPluginManager().registerEvents(this, this);

        // Register only after the rest of initialization completes, so consumers get a usable implementation
        getServer().getServicesManager().register(EconomyApi.class, api, this, ServicePriority.Normal);

        if (getServer().getPluginManager().isPluginEnabled("Vault")) {
            Currency vaultCurrency = currencies.stream().filter(c -> c.id().equals(vaultId)).findFirst()
                .orElseThrow(() -> new IllegalStateException("vault-currency is not a defined currency: " + vaultId));
            ServicePriority priority = readVaultPriority();
            VaultHook.register(this, api, vaultCurrency, view, priority);
            getLogger().info("Registered Vault Economy provider for currency " + vaultId + " at priority " + priority);
        } else {
            getLogger().warning("Vault not found; other plugins cannot use this economy through Vault.");
        }
    }

    /** {@code vault-priority} in config.yml; a missing or invalid value falls back to Normal with a warning. */
    private ServicePriority readVaultPriority() {
        String configured = getConfig().getString("vault-priority", "Normal").trim();
        for (ServicePriority priority : ServicePriority.values()) {
            if (priority.name().equalsIgnoreCase(configured)) {
                return priority;
            }
        }
        getLogger().warning("Invalid vault-priority '" + configured + "' (use Lowest, Low, Normal, High or Highest); using Normal.");
        return ServicePriority.Normal;
    }

    private List<Currency> readCurrencies(ConfigurationSection section) {
        if (section == null || section.getKeys(false).isEmpty()) {
            throw new IllegalStateException("config.yml needs at least one entry under 'currencies'");
        }
        List<Currency> result = new ArrayList<>();
        for (String id : section.getKeys(false)) {
            ConfigurationSection c = section.getConfigurationSection(id);
            if (c == null) {
                throw new IllegalStateException("currencies." + id + " must be a section");
            }
            int decimals = c.getInt("decimals", 0);
        // starting-balance is parsed as a string: a YAML double may be 0.30000000000000004
            OptionalLong starting = AmountParser.parse(c.getString("starting-balance", "0"), decimals);
            if (starting.isEmpty()) {
                throw new IllegalStateException("currencies." + id + ".starting-balance is invalid");
            }
            result.add(new Currency(id, c.getString("symbol", ""), decimals,
                c.getString("pattern", "#,##0"), starting.getAsLong()));
        }
        return List.copyOf(result);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        api.openAccount(event.getPlayer().getUniqueId());
    }

    @Override
    public void onDisable() {
        getServer().getServicesManager().unregisterAll(this);
        if (queue != null) { // onEnable may fail halfway
            queue.close(DRAIN_TIMEOUT_SECONDS);
        }
        if (store != null) {
            store.close();   // after the queue: its last writes still need the connection
        }
    }
}
```
