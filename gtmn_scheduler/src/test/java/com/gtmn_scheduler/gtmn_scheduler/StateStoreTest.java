package com.gtmn_scheduler.gtmn_scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class StateStoreTest {
    Path dir;
    Path file;
    MutableClock clock;

    @BeforeEach
    void setUp() throws IOException {
        dir = Files.createTempDirectory("gtmn-state-test");
        file = dir.resolve("calendar_state.txt");
        clock = MutableClock.atLocal(MutableClock.WEEK_START);
    }

    @AfterEach
    void tearDown() throws IOException {
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList())
                Files.deleteIfExists(p);
        }
    }

    Calendar newCalendar() {
        return new Calendar(clock, MutableClock.CLUB_ZONE, new StateStore(file, Calendar.ROOMS));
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
    void rolloverWhileRunningIsSaved() throws IOException {
        Calendar cal = newCalendar();
        cal.reserve(5, 1, Slots.index("tuesday", "20:00"), 2);
        clock.setLocal("2026-12-14T19:30");
        cal.halfHoursLeft(5); // any call triggers the rollover
        assertTrue(Files.readString(file).contains("week 2026-12-14T19:30"));
        assertFalse(Files.readString(file).contains("slot "));
    }

    @Test
    void missingFileStartsEmpty() {
        assertFalse(Files.exists(file));
        Calendar cal = newCalendar();
        assertEquals(6, cal.halfHoursLeft(5));
    }

    @Test
    void corruptFileStartsEmptyAndKeepsACopy() throws IOException {
        Files.writeString(file, "this is not a calendar\n");
        Calendar cal = newCalendar();
        assertEquals(6, cal.halfHoursLeft(5));
        assertTrue(Files.exists(dir.resolve("calendar_state.txt.corrupt")));
        cal.reserve(5, 1, Slots.index("tuesday", "20:00"), 1);
        assertTrue(newCalendar().whoHas(1, Slots.index("tuesday", "20:00")).isUser(5));
    }

    @Test
    void badLinesCountAsCorrupt() throws IOException {
        String[] bad = {
                "gtmn-state v1\nweek 2026-12-07T19:30\nslot 3 0 R\n",          // room out of range
                "gtmn-state v1\nweek 2026-12-07T19:30\nslot 1 336 R\n",        // index out of range
                "gtmn-state v1\nweek 2026-12-07T19:30\nslot 1 0 U\n",          // missing id
                "gtmn-state v1\nweek 2026-12-07T19:30\nslot 1 0 U abc\n",      // bad id
                "gtmn-state v1\nweek 2026-12-07T19:30\nslot 1 0 X\n",          // bad holder
                "gtmn-state v1\nweek yesterday\n",                              // bad date
                "gtmn-state v2\nweek 2026-12-07T19:30\n",                       // unknown version
                ""};
        StateStore store = new StateStore(file, Calendar.ROOMS);
        for (String content : bad) {
            Files.writeString(file, content);
            assertTrue(store.load().isEmpty(), content);
        }
    }

    @Test
    void noTempFileIsLeftBehind() throws IOException {
        Calendar cal = newCalendar();
        for (int i = 0; i < 5; i++)
            cal.reserve(100 + i, 1, i * 3 + 10, 1);
        try (Stream<Path> files = Files.list(dir)) {
            assertEquals(List.of("calendar_state.txt"), files.map(p -> p.getFileName().toString()).toList());
        }
    }

    @Test
    void saveCreatesMissingDirectories() {
        file = dir.resolve("nested/deeper/state.txt");
        newCalendar().reserve(5, 1, 10, 1);
        assertTrue(Files.exists(file));
    }
}
