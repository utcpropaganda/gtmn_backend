package com.gtmn_scheduler.gtmn_scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CalendarConcurrencyTest {
    static final int THREADS = 32;
    static final int ROUNDS = 25;

    MutableClock clock;
    Calendar cal;

    @BeforeEach
    void setUp() {
        clock = MutableClock.atLocal(MutableClock.WEEK_START);
        cal = new Calendar(clock, MutableClock.CLUB_ZONE, null);
    }

    static List<Object> runTogether(List<Callable<Object>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        try {
            CountDownLatch ready = new CountDownLatch(tasks.size());
            CountDownLatch go = new CountDownLatch(1);
            List<Future<Object>> futures = new ArrayList<>();
            for (Callable<Object> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    try {
                        return task.call();
                    } catch (BookingException e) {
                        return e;
                    }
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            List<Object> results = new ArrayList<>();
            for (Future<Object> f : futures)
                results.add(f.get(30, TimeUnit.SECONDS));
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    static long countSuccesses(List<Object> results) {
        return results.stream().filter(r -> !(r instanceof BookingException)).count();
    }

    @Test
    void manyPeopleBookingTheSameSlotOnlyOneWins() throws Exception {
        int slot = Slots.index("friday", "20:00");
        for (int round = 0; round < ROUNDS; round++) {
            cal.reset();
            List<Callable<Object>> tasks = new ArrayList<>();
            for (int t = 0; t < THREADS; t++) {
                long user = 1000 + t;
                tasks.add(() -> cal.reserve(user, 1, slot, 2));
            }
            List<Object> results = runTogether(tasks);
            assertEquals(1, countSuccesses(results), "round " + round);
            for (Object r : results)
                if (r instanceof BookingException e)
                    assertEquals(ErrorCode.SLOT_TAKEN, e.getCode());
            Holder first = cal.whoHas(1, slot);
            assertNotNull(first);
            assertEquals(first, cal.whoHas(1, slot + 1));
            int winners = 0;
            for (int t = 0; t < THREADS; t++)
                if (cal.halfHoursLeft(1000 + t) == 4)
                    winners++;
                else
                    assertEquals(6, cal.halfHoursLeft(1000 + t));
            assertEquals(1, winners);
        }
    }

    @Test
    void overlappingRandomBookingsNeverDoubleBook() throws Exception {
        Random random = new Random(42);
        for (int round = 0; round < ROUNDS; round++) {
            cal.reset();
            List<Callable<Object>> tasks = new ArrayList<>();
            Map<Integer, int[]> requests = new HashMap<>();
            for (int t = 0; t < THREADS; t++) {
                long user = 5000 + t;
                int room = 1 + random.nextInt(2);
                int start = 100 + random.nextInt(12); // 32 people fighting over ~16 slots
                int len = 1 + random.nextInt(6);
                requests.put(t, new int[] {room, start, len});
                tasks.add(() -> cal.reserve(user, room, start, len));
            }
            List<Object> results = runTogether(tasks);

            Holder[][] snap = cal.snapshot();
            for (int t = 0; t < THREADS; t++) {
                int[] req = requests.get(t);
                Holder me = Holder.user(5000 + t);
                boolean won = !(results.get(t) instanceof BookingException);
                int owned = 0;
                for (Holder[] row : snap)
                    for (Holder h : row)
                        if (me.equals(h))
                            owned++;
                if (won) {
                    assertEquals(req[2], owned, "round " + round + " user " + t);
                    for (int i = req[1]; i < req[1] + req[2]; i++)
                        assertEquals(me, snap[req[0] - 1][i]);
                } else {
                    assertEquals(0, owned, "a loser must own nothing");
                }
            }
        }
    }

    @Test
    void onePersonSpammingBookingsCannotGoOverThreeHours() throws Exception {
        long alice = 1489290466573947033L;
        for (int round = 0; round < ROUNDS; round++) {
            cal.reset();
            List<Callable<Object>> tasks = new ArrayList<>();
            for (int t = 0; t < THREADS; t++) {
                int slot = 50 + t * 2; // all different, all free
                tasks.add(() -> cal.reserve(alice, 1 + (slot % 2), slot, 1));
            }
            List<Object> results = runTogether(tasks);
            assertEquals(6, countSuccesses(results), "exactly 3 hours' worth succeed");
            assertEquals(0, cal.halfHoursLeft(alice));
            for (Object r : results)
                if (r instanceof BookingException e)
                    assertEquals(ErrorCode.NOT_ENOUGH_HOURS, e.getCode());
        }
    }

    @Test
    void doubleCancelAtTheSameTimeRefundsOnce() throws Exception {
        long alice = 77;
        int slot = Slots.index("thursday", "15:00");
        for (int round = 0; round < ROUNDS; round++) {
            cal.reset();
            cal.reserve(alice, 1, slot, 4);
            List<Callable<Object>> tasks = new ArrayList<>();
            for (int t = 0; t < THREADS; t++)
                tasks.add(() -> cal.cancel(alice, 1, slot));
            List<Object> results = runTogether(tasks);
            assertEquals(1, countSuccesses(results));
            assertEquals(6, cal.halfHoursLeft(alice));
        }
    }

    @Test
    void bookingAndCancellingTogetherKeepsHoursConsistent() throws Exception {
        int base = Slots.index("tuesday", "08:00");
        AtomicInteger ops = new AtomicInteger();
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int t = 0; t < THREADS; t++) {
            long user = 9000 + (t % 4); // 4 people, 8 threads each
            int slot = base + (t % 8);
            tasks.add(() -> {
                for (int i = 0; i < 200; i++) {
                    try {
                        if (i % 2 == 0)
                            cal.reserve(user, 1, slot, 1);
                        else
                            cal.cancel(user, 1, slot);
                    } catch (BookingException ignored) {
                        // taken / nothing to cancel / out of hours are all expected here
                    }
                    ops.incrementAndGet();
                }
                return null;
            });
        }
        runTogether(tasks);
        assertEquals(THREADS * 200, ops.get());
        // hours left must equal 3h minus what each person holds
        Holder[][] snap = cal.snapshot();
        for (int u = 0; u < 4; u++) {
            long user = 9000 + u;
            int held = 0;
            for (Holder[] row : snap)
                for (Holder h : row)
                    if (h != null && h.isUser(user))
                        held++;
            assertTrue(held <= 6, "never more than 3 hours");
            assertEquals(6 - held, cal.halfHoursLeft(user));
        }
    }

    @Test
    void officerBlockAndMemberBookingsRacingStayConsistent() throws Exception {
        int start = Slots.index("saturday", "12:00");
        for (int round = 0; round < ROUNDS; round++) {
            cal.reset();
            List<Callable<Object>> tasks = new ArrayList<>();
            tasks.add(() -> cal.block(Holder.Type.RECORDING, List.of(1, 2), start, 8));
            for (int t = 0; t < THREADS - 1; t++) {
                long user = 300 + t;
                int room = 1 + t % 2;
                int slot = start + t % 8;
                tasks.add(() -> cal.reserve(user, room, slot, 1));
            }
            runTogether(tasks);
            for (int r = 1; r <= 2; r++)
                for (int i = start; i < start + 8; i++)
                    assertEquals(Holder.RECORDING, cal.whoHas(r, i), "round " + round);
            for (int t = 0; t < THREADS - 1; t++)
                assertEquals(6, cal.halfHoursLeft(300 + t), "everyone got their hours back");
        }
    }
}
