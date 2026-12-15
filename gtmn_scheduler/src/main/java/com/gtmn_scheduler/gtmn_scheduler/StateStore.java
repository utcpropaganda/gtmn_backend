package com.gtmn_scheduler.gtmn_scheduler;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** One scheduler owns the live calendar. A stale writer must reload before retrying. */
public class StateStore {
    public record State(LocalDateTime weekStart, Holder[][] slots) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private long revision;

    public StateStore(JdbcTemplate jdbc, TransactionTemplate transactions) {
        this.jdbc = jdbc;
        this.transactions = transactions;
    }

    public Optional<State> load() {
        return jdbc.query("""
                select c.revision, c.week_start, s.room, s.slot_index, s.kind, s.discord_id
                from gtmn.calendar c left join gtmn.slots s on true where c.id = 1
                """, rs -> {
            if (!rs.next())
                throw new IllegalStateException("Missing calendar row");
            revision = rs.getLong("revision");
            LocalDateTime week = rs.getObject("week_start", LocalDateTime.class);
            Holder[][] slots = new Holder[Calendar.ROOMS][Slots.SLOTS_PER_WEEK];
            do {
                String kind = rs.getString("kind");
                if (kind != null) {
                    if (week == null)
                        throw new IllegalStateException("Missing calendar week");
                    slots[rs.getInt("room") - 1][rs.getInt("slot_index")] =
                            new Holder(Holder.Type.valueOf(kind), rs.getLong("discord_id"));
                }
            } while (rs.next());
            return Optional.ofNullable(week).map(start -> new State(start, slots));
        });
    }

    public void save(LocalDateTime weekStart, Holder[][] slots) {
        List<Object[]> rows = new ArrayList<>();
        for (int room = 0; room < slots.length; room++) {
            for (int index = 0; index < slots[room].length; index++) {
                Holder h = slots[room][index];
                if (h != null)
                    rows.add(new Object[]{room + 1, index, h.type().name(),
                            h.type() == Holder.Type.USER ? h.discordId() : null});
            }
        }
        transactions.executeWithoutResult(status -> {
            int changed = jdbc.update("""
                    update gtmn.calendar set week_start = ?, revision = revision + 1
                    where id = 1 and revision = ?
                    """, weekStart, revision);
            if (changed != 1)
                throw new ConcurrentModificationException("Calendar changed on another scheduler");
            jdbc.update("delete from gtmn.slots");
            if (!rows.isEmpty())
                jdbc.batchUpdate("insert into gtmn.slots (room, slot_index, kind, discord_id) values (?, ?, ?, ?)", rows);
        });
        revision++;
    }
}
