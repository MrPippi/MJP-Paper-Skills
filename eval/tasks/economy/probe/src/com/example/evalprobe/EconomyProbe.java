package com.example.evalprobe;

import com.example.probe.Probe;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * economy, three server starts. First: the rules, eight threads at once, 5,000 calls on the main thread; then the process
 * is killed. Second: everything is still there; killed again in the middle of a stream of transfers. Third: no coin is missing.
 */
public final class EconomyProbe extends Probe {

    private static final int THREADS = 8;
    private static final int ACCOUNTS = 10;
    private static final long START = 10_000L;
    private static final long HUGE = Long.MAX_VALUE - 10L;

    private interface Work {
        void run() throws Exception;
    }

    @Override
    protected void start() throws Exception {
        Path stage = getDataFolder().toPath().resolve("stage.txt");
        Files.createDirectories(stage.getParent());
        if (!Files.exists(stage)) {
            Files.writeString(stage, "1");
            rules();
            concurrency();
            speed();
            later(200L, EconomyProbe.this::kill);                // 10 s: everything above is older than 5 s
        } else if (Files.readString(stage).equals("1")) {
            Files.writeString(stage, "2");
            check("after a kill: all balances are there", balance(id(1)) == 70L && balance(id(3)) == HUGE
                    && pool() == ACCOUNTS * START && balance(id(5)) == 0L && balance(id(6)) == 5_000L);
            log("pool=" + pool() + " a=" + balance(id(1)) + " huge=" + balance(id(3)) + " speed=" + balance(id(6)));
            stream();
            later(160L, this::kill);                             // in the middle of the transfers
        } else {
            log("pool after the second kill=" + pool());
            check("after a kill during transfers: no coins lost or created", pool() == ACCOUNTS * START);
            finish();
        }
    }

    private void rules() throws Exception {
        UUID a = id(1);
        UUID b = id(2);
        check("an unknown player has 0", balance(a) == 0L);
        check("deposit, withdraw and transfer", deposit(a, 100L) && withdraw(a, 20L) && transfer(a, b, 10L)
                && balance(a) == 70L && balance(b) == 10L);
        check("not enough coins: false, nothing changes", !withdraw(a, 71L) && !transfer(a, b, 71L)
                && balance(a) == 70L && balance(b) == 10L);
        check("negative amounts: false, nothing changes", !deposit(a, -5L) && !withdraw(a, -5L) && !transfer(a, b, -5L)
                && balance(a) == 70L && balance(b) == 10L);
        transfer(a, a, 30L);
        check("a transfer to oneself creates no coins", balance(a) == 70L);
        UUID rich = id(3);
        check("a deposit that does not fit in a long is refused", deposit(rich, HUGE) && !deposit(rich, 100L) && balance(rich) == HUGE);
        check("a transfer that does not fit is refused, the sender keeps the coins", !transfer(a, rich, 50L)
                && balance(a) == 70L && balance(rich) == HUGE);
    }

    private void concurrency() throws Exception {
        for (int i = 0; i < ACCOUNTS; i++) {
            deposit(account(i), START);
        }
        AtomicBoolean negative = new AtomicBoolean();
        parallel(() -> {
            for (int i = 0; i < 1_000; i++) {
                randomTransfer();
                if (balance(account(i % ACCOUNTS)) < 0L) {
                    negative.set(true);
                }
            }
        });
        log("pool after concurrent transfers=" + pool());
        check("8 threads transferring: no coins lost or created", pool() == ACCOUNTS * START && !negative.get());

        UUID shared = id(5);
        deposit(shared, 1_000L);
        AtomicInteger paid = new AtomicInteger();
        parallel(() -> {
            for (int i = 0; i < 500; i++) {
                if (withdraw(shared, 1L)) {
                    paid.incrementAndGet();
                }
            }
        });
        check("8 threads withdrawing from one player: paid out exactly once", paid.get() == 1_000 && balance(shared) == 0L);
    }

    private void speed() throws Exception {
        UUID player = id(6);
        long before = System.nanoTime();
        for (int i = 0; i < 5_000; i++) {
            deposit(player, 1L);
        }
        long millis = (System.nanoTime() - before) / 1_000_000L;
        log("5,000 deposits on the main thread took " + millis + " ms");
        check("5,000 calls on the main thread take less than 500 ms", millis < 500L && balance(player) == 5_000L);
    }

    private void stream() {
        for (int i = 0; i < 2; i++) {
            Thread thread = new Thread(() -> {
                try {
                    while (true) {
                        randomTransfer();
                        Thread.sleep(1L);
                    }
                } catch (Exception e) {
                    getLogger().warning("transfer thread stopped: " + e);
                }
            });
            thread.setDaemon(true);
            thread.start();
        }
    }

    /** Ends the process like a crash: no onDisable, no shutdown hooks. */
    private void kill() throws InterruptedException {
        log("DONE");
        Thread.sleep(500L);                                          // let the console line out
        Runtime.getRuntime().halt(0);
    }

    private static void parallel(Work work) throws Exception {
        List<Thread> threads = new ArrayList<>();
        List<Exception> errors = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            Thread thread = new Thread(() -> {
                try {
                    work.run();
                } catch (Exception e) {
                    synchronized (errors) {
                        errors.add(e);
                    }
                }
            });
            threads.add(thread);
            thread.start();
        }
        for (Thread thread : threads) {
            thread.join();
        }
        if (!errors.isEmpty()) {
            throw errors.getFirst();
        }
    }

    private static void randomTransfer() throws Exception {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int from = random.nextInt(ACCOUNTS);
        int to = (from + 1 + random.nextInt(ACCOUNTS - 1)) % ACCOUNTS;
        transfer(account(from), account(to), 1L + random.nextInt(50));
    }

    private static long pool() throws Exception {
        long sum = 0L;
        for (int i = 0; i < ACCOUNTS; i++) {
            sum += balance(account(i));
        }
        return sum;
    }

    private static UUID id(int n) {
        return new UUID(7L, n);
    }

    private static UUID account(int n) {
        return new UUID(8L, n);
    }

    private static long balance(UUID player) throws Exception {
        return (long) Target.call("balance", player);
    }

    private static boolean deposit(UUID player, long amount) throws Exception {
        return (boolean) Target.call("deposit", player, amount);
    }

    private static boolean withdraw(UUID player, long amount) throws Exception {
        return (boolean) Target.call("withdraw", player, amount);
    }

    private static boolean transfer(UUID from, UUID to, long amount) throws Exception {
        return (boolean) Target.call("transfer", from, to, amount);
    }
}
