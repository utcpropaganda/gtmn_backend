package com.gtmn_scheduler.gtmn_scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.junit.jupiter.api.Assertions.assertThrows;
import java.util.ConcurrentModificationException;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.core.io.ClassPathResource;

class StateStoreTest {
    SingleConnectionDataSource db;
    JdbcTemplate jdbc;
    MutableClock clock;

    @BeforeEach
    void setUp() {
        db = new SingleConnectionDataSource("jdbc:h2:mem:", "sa", "", true);
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(db);
        jdbc = new JdbcTemplate(db);
        clock = MutableClock.atLocal(MutableClock.WEEK_START);
    }

    @AfterEach
    void tearDown() {
        db.destroy();
    }

    Calendar newCalendar() {
        var tx = new TransactionTemplate(new DataSourceTransactionManager(db));
        return new Calendar(clock, MutableClock.CLUB_ZONE, new StateStore(jdbc, tx));
    }

    @Test
    void bookingsSurviveARestart() {
        Calendar cal = newCalendar();
        cal.reserve(1489290466573947033L, 1, Slots.index("tuesday", "20:00"), 2);
        cal.block(Holder.Type.RECORDING, List.of(1, 2), Slots.index("saturday", "12:00"), 1);
        cal.block(Holder.Type.CLOSED, List.of(2), Slots.index("sunday", "12:00"), 1);

        Calendar restarted = newCalendar();
        assertTrue(restarted.whoHas(1, Slots.index("tuesday", "20:30")).isUser(1489290466573947033L));
        assertEquals(Holder.RECORDING, restarted.whoHas(2, Slots.index("saturday", "12:00")));
        assertEquals(Holder.CLOSED, restarted.whoHas(2, Slots.index("sunday", "12:00")));
        assertNull(restarted.whoHas(1, Slots.index("sunday", "12:00")));
        assertEquals(4, restarted.halfHoursLeft(1489290466573947033L));
    }

    @Test
    void cancellationsAreSavedToo() {
        Calendar cal = newCalendar();
        cal.reserve(5, 1, Slots.index("tuesday", "20:00"), 2);
        cal.cancel(5, 1, Slots.index("tuesday", "20:00"));
        assertNull(newCalendar().whoHas(1, Slots.index("tuesday", "20:00")));
    }

    @Test
    void stateFromAnEarlierWeekIsDropped() {
        newCalendar().reserve(5, 1, Slots.index("tuesday", "20:00"), 2);
        clock.setLocal("2026-12-15T10:00"); // server was down over the monday reset
        Calendar restarted = newCalendar();
        assertNull(restarted.whoHas(1, Slots.index("tuesday", "20:00")));
        assertEquals(6, restarted.halfHoursLeft(5));
    }

    @Test
    void rolloverWhileRunningIsSaved() {
        Calendar cal = newCalendar();
        cal.reserve(5, 1, Slots.index("tuesday", "20:00"), 2);
        clock.setLocal("2026-12-14T19:30");
        cal.halfHoursLeft(5); // any call triggers the rollover
        assertEquals(0, jdbc.queryForObject("select count(*) from gtmn.slots", Integer.class));
        assertEquals(cal.getWeekStart(), jdbc.queryForObject(
                "select week_start from gtmn.calendar", java.time.LocalDateTime.class));
    }

    @Test
    void staleWriterReloadsInsteadOfReplacingBookings() {
        Calendar stale = newCalendar();
        newCalendar().reserve(1, 1, 10, 1);
        assertThrows(ConcurrentModificationException.class, () -> stale.reserve(2, 2, 11, 1));
        assertNull(stale.whoHas(2, 11));
        assertTrue(stale.whoHas(1, 10).isUser(1));
    }

    @Test
    void failedBatchRollsBackAndReloads() {
        Calendar cal = newCalendar();
        cal.reserve(1, 1, 10, 1);
        jdbc.execute("alter table gtmn.slots add constraint simulate_failure check (room = 1)");
        assertThrows(DataAccessException.class, () -> cal.reserve(2, 2, 11, 1));
        assertNull(cal.whoHas(2, 11));
        assertTrue(newCalendar().whoHas(1, 10).isUser(1));
        cal.reset();
        assertNull(newCalendar().whoHas(1, 10));
    }
}
