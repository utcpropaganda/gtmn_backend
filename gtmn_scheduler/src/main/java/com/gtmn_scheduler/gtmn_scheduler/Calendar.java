package com.gtmn_scheduler.gtmn_scheduler;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * booking engine
 * 2 rooms x 336 half hour solts
 * reserve, cancel, block, unblock, reset, weekly rollover, hour limits
 * Calendar
 */

public class Calendar {
    public static final int ROOMS = 2;
    public static final int MAX_MEMBER_HALF_HOURS = 6; // 3 hours
    public static final double MAX_MEMBER_HOURS = MAX_MEMBER_HALF_HOURS / 2.0;

    public record Range(int room, int startIndex, int halfHours) {}
    public record ReserveResult(int room, int startIndex, int halfHours, int halfHoursLeft) {}
    public record CancelResult(List<Range> freed, int halfHoursLeft) {}
    public record Displaced(long discordId, int room, int startIndex, int halfHours) {}
    public record BlockResult(List<Displaced> displaced) {}

    private final Clock clock;
    private final ZoneId zone;
    private final StateStore store; // null = don't persist
    private final Holder[][] slots = new Holder[ROOMS][Slots.SLOTS_PER_WEEK];
    private LocalDateTime weekStart;
    private boolean needsReload;

    public Calendar(Clock clock, ZoneId zone, StateStore store) {
        this.clock = clock;
        this.zone = zone;
        this.store = store;
        this.weekStart = Slots.weekStart(localNow());
        if (store != null)
            reload();
    }

    private void reload() {
        var saved = store.load();
        clearUnlocked();
        weekStart = Slots.weekStart(localNow());
        saved.filter(state -> state.weekStart().equals(weekStart)).ifPresent(state -> {
            for (int r = 0; r < ROOMS; r++)
                System.arraycopy(state.slots()[r], 0, slots[r], 0, Slots.SLOTS_PER_WEEK);
        });
        needsReload = false;
    }

    // member actions

    public synchronized ReserveResult reserve(long discordId, int room, int start, int halfHours) {
        rollover();
        checkRoom(room);
        checkIndex(start);
        if (halfHours < 1 || halfHours > MAX_MEMBER_HALF_HOURS)
            throw new BookingException(ErrorCode.INVALID_DURATION, "duration must be 0.5 to 3 hours");
        if (start < currentIndex())
            throw new BookingException(ErrorCode.SLOT_IN_PAST,
                    Slots.dayName(start) + " " + Slots.timeOf(start) + " has already passed this week");
        if (start + halfHours > Slots.SLOTS_PER_WEEK)
            throw new BookingException(ErrorCode.OUT_OF_WEEK,
                    "bookings can't run past the weekly reset at monday 19:30");

        int left = halfHoursLeftUnlocked(discordId);
        if (halfHours > left)
            throw new BookingException(ErrorCode.NOT_ENOUGH_HOURS,
                    "you only have " + Slots.formatHours(left / 2.0) + " hours left this week",
                    Map.of("hoursLeft", left / 2.0));

        Holder[] row = slots[room - 1];
        for (int i = start; i < start + halfHours; i++) {
            Holder h = row[i];
            if (h != null) {
                String when = Slots.dayName(i) + " " + Slots.timeOf(i);
                String msg = switch (h.type()) {
                    case USER -> h.discordId() == discordId
                            ? "you already have room " + room + " at " + when
                            : "room " + room + " is already reserved at " + when;
                    case RECORDING -> "room " + room + " is booked for a recording session at " + when;
                    case CLOSED -> "room " + room + " is closed at " + when;
                };
                throw new BookingException(ErrorCode.SLOT_TAKEN, msg, Map.of(
                        "holder", h.toJson(), "day", Slots.dayName(i), "time", Slots.timeOf(i)));
            }
        }
        Holder me = Holder.user(discordId);
        for (int i = start; i < start + halfHours; i++)
            row[i] = me;
        persist();
        return new ReserveResult(room, start, halfHours, left - halfHours);
    }

    public synchronized CancelResult cancel(long discordId, int room, int start) {
        rollover();
        checkRoom(room);
        checkIndex(start);
        if (start < currentIndex())
            throw new BookingException(ErrorCode.SLOT_IN_PAST,
                    Slots.dayName(start) + " " + Slots.timeOf(start) + " has already passed; past time can't be cancelled");
        Holder[] row = slots[room - 1];
        if (row[start] == null || !row[start].isUser(discordId))
            throw new BookingException(ErrorCode.NO_BOOKING,
                    "you don't have room " + room + " reserved at " + Slots.dayName(start) + " " + Slots.timeOf(start));
        int i = start;
        while (i < Slots.SLOTS_PER_WEEK && row[i] != null && row[i].isUser(discordId)) {
            row[i] = null;
            i++;
        }
        persist();
        return new CancelResult(List.of(new Range(room, start, i - start)), halfHoursLeftUnlocked(discordId));
    }

    public synchronized CancelResult cancelAll(long discordId) {
        rollover();
        int from = currentIndex();
        List<Range> freed = new ArrayList<>();
        for (int r = 0; r < ROOMS; r++) {
            int runStart = -1;
            for (int i = from; i <= Slots.SLOTS_PER_WEEK; i++) {
                boolean mine = i < Slots.SLOTS_PER_WEEK && slots[r][i] != null && slots[r][i].isUser(discordId);
                if (mine) {
                    slots[r][i] = null;
                    if (runStart < 0)
                        runStart = i;
                } else if (runStart >= 0) {
                    freed.add(new Range(r + 1, runStart, i - runStart));
                    runStart = -1;
                }
            }
        }
        if (!freed.isEmpty())
            persist();
        return new CancelResult(freed, halfHoursLeftUnlocked(discordId));
    }

    public synchronized Holder whoHas(int room, int index) {
        rollover();
        checkRoom(room);
        checkIndex(index);
        return slots[room - 1][index];
    }

    public synchronized int halfHoursLeft(long discordId) {
        rollover();
        return halfHoursLeftUnlocked(discordId);
    }

    // officer actions
    public synchronized BlockResult block(Holder.Type type, List<Integer> rooms, int start, int halfHours) {
        rollover();
        Holder block = Holder.block(type);
        for (int room : rooms)
            checkRoom(room);
        checkIndex(start);
        if (halfHours < 1)
            throw new BookingException(ErrorCode.INVALID_DURATION, "duration must be more than 0");
        if (start + halfHours > Slots.SLOTS_PER_WEEK)
            throw new BookingException(ErrorCode.OUT_OF_WEEK, "blocks can't run past the weekly reset at monday 19:30");

        List<Displaced> displaced = new ArrayList<>();
        for (int room : rooms) {
            Holder[] row = slots[room - 1];
            long runUser = 0;
            int runStart = -1;
            for (int i = start; i <= start + halfHours; i++) {
                Holder h = i < start + halfHours ? row[i] : null;
                long user = (h != null && h.type() == Holder.Type.USER) ? h.discordId() : 0;
                boolean hasUser = h != null && h.type() == Holder.Type.USER;
                if (runStart >= 0 && (!hasUser || user != runUser)) {
                    displaced.add(new Displaced(runUser, room, runStart, i - runStart));
                    runStart = -1;
                }
                if (hasUser && runStart < 0) {
                    runStart = i;
                    runUser = user;
                }
                if (i < start + halfHours)
                    row[i] = block;
            }
        }
        persist();
        return new BlockResult(displaced);
    }

    /** Removes a block of the given type in the given rooms, from start until it ends. */
    public synchronized List<Range> unblock(Holder.Type type, List<Integer> rooms, int start) {
        rollover();
        Holder block = Holder.block(type);
        for (int room : rooms)
            checkRoom(room);
        checkIndex(start);
        List<Range> freed = new ArrayList<>();
        for (int room : rooms) {
            Holder[] row = slots[room - 1];
            int i = start;
            while (i < Slots.SLOTS_PER_WEEK && block.equals(row[i])) {
                row[i] = null;
                i++;
            }
            if (i > start)
                freed.add(new Range(room, start, i - start));
        }
        if (freed.isEmpty()) {
            String what = type == Holder.Type.RECORDING ? "recording session" : "closure";
            throw new BookingException(ErrorCode.NO_BLOCK,
                    "there is no " + what + " starting at " + Slots.dayName(start) + " " + Slots.timeOf(start));
        }
        persist();
        return freed;
    }

    public synchronized void reset() {
        if (needsReload)
            reload();
        weekStart = Slots.weekStart(localNow());
        clearUnlocked();
        persist();
    }

    // reading

    // copy of all slots: [room - 1][index], null = free.
    public synchronized Holder[][] snapshot() {
        rollover();
        Holder[][] copy = new Holder[ROOMS][];
        for (int r = 0; r < ROOMS; r++)
            copy[r] = slots[r].clone();
        return copy;
    }

    public synchronized LocalDateTime getWeekStart() {
        rollover();
        return weekStart;
    }

    public int currentIndex() {
        return Slots.currentIndex(localNow());
    }

    // helpers

    private LocalDateTime localNow() {
        return LocalDateTime.ofInstant(clock.instant(), zone);
    }

    private void rollover() {
        if (needsReload)
            reload();
        LocalDateTime current = Slots.weekStart(localNow());
        if (!current.equals(weekStart)) {
            weekStart = current;
            clearUnlocked();
            persist();
        }
    }

    private void clearUnlocked() {
        for (Holder[] row : slots)
            java.util.Arrays.fill(row, null);
    }

    private int halfHoursLeftUnlocked(long discordId) {
        int used = 0;
        for (Holder[] row : slots)
            for (Holder h : row)
                if (h != null && h.isUser(discordId))
                    used++;
        return Math.max(0, MAX_MEMBER_HALF_HOURS - used);
    }

    private static void checkRoom(int room) {
        if (room < 1 || room > ROOMS)
            throw new BookingException(ErrorCode.INVALID_ROOM, "room must be 1 or 2");
    }

    private static void checkIndex(int index) {
        if (index < 0 || index >= Slots.SLOTS_PER_WEEK)
            throw new BookingException(ErrorCode.INVALID_TIME, "time is outside the booking week");
    }

    private void persist() {
        if (store != null) {
            // A failed commit can have an unknown outcome. Reload before serving any more requests.
            needsReload = true;
            store.save(weekStart, slots);
            needsReload = false;
        }
    }
}
