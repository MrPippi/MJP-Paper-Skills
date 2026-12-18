package com.example.probe.economy;

import com.example.economy.api.EconomyApi;
import com.example.economy.api.EconomyResult;
import com.example.economy.domain.Currency;
import com.example.economy.domain.Escrow;
import com.example.economy.domain.Ledger;
import com.example.economy.trade.ItemTrade;
import com.example.probe.Probe;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;
import com.example.economy.storage.WriteBehindQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** paper-economy-ledger: balances and accounts survive a restart, and a failed settlement gives nothing away. */
public final class EconomyProbe extends Probe {

    private static final UUID ALICE = UUID.fromString("00000000-0000-4000-8000-00000000000a");
    private static final UUID BOB = UUID.fromString("00000000-0000-4000-8000-00000000000b");
    private static final UUID EMPTY = UUID.fromString("00000000-0000-4000-8000-00000000000c");

    @Override
    protected void start() throws Exception {
        EconomyApi economy = getServer().getServicesManager().load(EconomyApi.class);
        check("economy service is registered", economy != null);
        Path marker = getDataFolder().toPath().resolve("restarted");
        if (Files.exists(marker)) {
            secondStart(economy);
        } else {
            Files.createDirectories(marker.getParent());
            Files.writeString(marker, "x");
            firstStart(economy);
        }
        retryQueue();
    }

    private void firstStart(EconomyApi economy) {
        economy.openAccount(ALICE);
        economy.openAccount(BOB);
        economy.openAccount(EMPTY);
        check("deposit, transfer and withdraw succeed",
                economy.deposit(ALICE, "coins", 10_000L, "probe") == EconomyResult.OK
                        && economy.transfer(ALICE, BOB, "coins", 2_500L, "probe") == EconomyResult.OK
                        && economy.withdraw(BOB, "coins", 500L, "probe") == EconomyResult.OK
                        && economy.deposit(BOB, "gems", 7L, "probe") == EconomyResult.OK);
        failedSettlement();
    }

    private void secondStart(EconomyApi economy) {
        check("restart: balances are kept", economy.balance(ALICE, "coins").equals(OptionalLong.of(7_500L))
                && economy.balance(BOB, "coins").equals(OptionalLong.of(2_000L))
                && economy.balance(BOB, "gems").equals(OptionalLong.of(7L)));
        check("restart: an account that never moved money still exists", economy.hasAccount(EMPTY));
        check("restart: opening an existing account does not grant the starting balance again", !economy.openAccount(ALICE));
    }

    /** The seller has no account, so the payment fails after the items have moved. */
    private void failedSettlement() {
        Ledger ledger = new Ledger(List.of(new Currency("coins", "$", 2, "#,##0", 1_000L)), () -> 0L, batch -> { });
        ledger.open(ALICE);
        Map<UUID, Map<String, Integer>> stock = new HashMap<>();
        stock.put(BOB, new HashMap<>(Map.of("diamond", 16)));
        var result = new ItemTrade(new Escrow(ledger), stock).buy(ALICE, BOB, "diamond", 16, "coins", 1_000L);
        check("trade with a seller who cannot be paid reports SETTLEMENT_FAILED", result.outcome() == Escrow.Outcome.SETTLEMENT_FAILED);
        check("failed settlement refunds the buyer", ledger.balance(ALICE, "coins").equals(OptionalLong.of(1_000L)));
        check("failed settlement gives the items back to the seller",
                stock.get(BOB).getOrDefault("diamond", 0) == 16 && stock.getOrDefault(ALICE, Map.of()).getOrDefault("diamond", 0) == 0);
    }

    /** A write that fails stays at the head of the queue and is retried before the writes behind it. */
    private void retryQueue() {
        WriteBehindQueue queue = new WriteBehindQueue(getLogger(), "probe-writer");
        List<String> written = new CopyOnWriteArrayList<>();
        AtomicInteger attempts = new AtomicInteger();
        queue.submit("first", () -> {
            if (attempts.incrementAndGet() == 1) {
                throw new IllegalStateException("simulated database error");
            }
            written.add("first");
        });
        queue.submit("second", () -> written.add("second"));
        later(140L, () -> {                                   // the retry delay is 5 seconds
            log("attempts " + attempts.get() + ", written " + written);
            check("a failed ledger write is retried in order", written.equals(List.of("first", "second")));
            queue.close(5);
            finish();
        });
    }
}
