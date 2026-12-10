package com.gtmn_scheduler.gtmn_scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class CalendarTest {
    static final long ALICE = 1489290466573947033L;
    static final long BOB = 222222222222222222L;
    static final long CAROL = 333333333333333333L;

    MutableClock clock;
    Calendar cal;

    @BeforeEach
    void setUp() {
        clock = MutableClock.atLocal(MutableClock.WEEK_START); // monday 19:30: whole week ahead
        cal = new Calendar(clock, MutableClock.CLUB_ZONE, null);
    }

    static int at(String day, String time) {
        return Slots.index(day, time);
    }

    static BookingException assertCode(ErrorCode code, Executable action) {
        BookingException e = assertThrows(BookingException.class, action);
        assertEquals(code, e.getCode(), e.getMessage());
        return e;
    }

    @Test
    void reserveTakesTheSlotsAndUsesHours() {
        Calendar.ReserveResult r = cal.reserve(ALICE, 1, at("tuesday", "18:00"), 3);
        assertEquals(3, r.halfHoursLeft());
        assertEquals(6 - 3, cal.halfHoursLeft(ALICE));
        assertTrue(cal.whoHas(1, at("tuesday", "18:00")).isUser(ALICE));
        assertTrue(cal.whoHas(1, at("tuesday", "18:30")).isUser(ALICE));
        assertTrue(cal.whoHas(1, at("tuesday", "19:00")).isUser(ALICE));
        assertNull(cal.whoHas(1, at("tuesday", "19:30")), "booking ends after 1.5 hours");
        assertNull(cal.whoHas(1, at("tuesday", "17:30")));
        assertNull(cal.whoHas(2, at("tuesday", "18:00")), "other room untouched");
    }

    @Test
    void newMembersHaveThreeHours() {
        assertEquals(6, cal.halfHoursLeft(CAROL));
    }

    @Test
    void canUseAllThreeHoursInOneBooking() {
        cal.reserve(ALICE, 2, at("friday", "20:00"), 6);
        assertEquals(0, cal.halfHoursLeft(ALICE));
        BookingException e = assertCode(ErrorCode.NOT_ENOUGH_HOURS, () -> cal.reserve(ALICE, 1, at("saturday", "10:00"), 1));
        assertEquals(0.0, e.getDetails().get("hoursLeft"));
    }

    @Test
    void canUseAllThreeHoursInHalfHourPieces() {
        for (int i = 0; i < 6; i++)
            cal.reserve(ALICE, 1, at("wednesday", "10:00") + i * 2, 1);
        assertEquals(0, cal.halfHoursLeft(ALICE));
        assertCode(ErrorCode.NOT_ENOUGH_HOURS, () -> cal.reserve(ALICE, 1, at("thursday", "10:00"), 1));
    }

    @Test
    void cannotBookMoreThanHoursLeft() {
        cal.reserve(ALICE, 1, at("tuesday", "10:00"), 4);
        BookingException e = assertCode(ErrorCode.NOT_ENOUGH_HOURS, () -> cal.reserve(ALICE, 1, at("tuesday", "14:00"), 3));
        assertEquals(1.0, e.getDetails().get("hoursLeft"));
        assertNull(cal.whoHas(1, at("tuesday", "14:00")), "failed booking takes nothing");
        cal.reserve(ALICE, 1, at("tuesday", "14:00"), 2);
        assertEquals(0, cal.halfHoursLeft(ALICE));
    }

    @Test
    void hoursAreSharedAcrossBothRooms() {
        cal.reserve(ALICE, 1, at("tuesday", "10:00"), 3);
        cal.reserve(ALICE, 2, at("tuesday", "10:00"), 3);
        assertEquals(0, cal.halfHoursLeft(ALICE));
    }

    @Test
    void durationOutsideHalfToThreeHoursIsRejected() {
        assertCode(ErrorCode.INVALID_DURATION, () -> cal.reserve(ALICE, 1, at("tuesday", "10:00"), 0));
        assertCode(ErrorCode.INVALID_DURATION, () -> cal.reserve(ALICE, 1, at("tuesday", "10:00"), -1));
        assertCode(ErrorCode.INVALID_DURATION, () -> cal.reserve(ALICE, 1, at("tuesday", "10:00"), 7));
        assertEquals(6, cal.halfHoursLeft(ALICE));
    }

    @Test
    void roomMustBeOneOrTwo() {
        for (int room : new int[] {0, 3, -1, 99, Integer.MAX_VALUE, Integer.MIN_VALUE})
            assertCode(ErrorCode.INVALID_ROOM, () -> cal.reserve(ALICE, room, at("tuesday", "10:00"), 1));
    }

    @Test
    void indexOutsideTheWeekIsRejected() {
        assertCode(ErrorCode.INVALID_TIME, () -> cal.reserve(ALICE, 1, -1, 1));
        assertCode(ErrorCode.INVALID_TIME, () -> cal.reserve(ALICE, 1, 336, 1));
        assertCode(ErrorCode.INVALID_TIME, () -> cal.whoHas(1, 500));
    }

    @Test
    void takenSlotIsRejectedAndSaysWhoHasIt() {
        cal.reserve(ALICE, 1, at("tuesday", "20:00"), 2);
        BookingException e = assertCode(ErrorCode.SLOT_TAKEN, () -> cal.reserve(BOB, 1, at("tuesday", "20:00"), 1));
        assertEquals(Map.of("type", "user", "discordId", Long.toString(ALICE)), e.getDetails().get("holder"));
        assertEquals("tuesday", e.getDetails().get("day"));
        assertEquals("20:00", e.getDetails().get("time"));
        assertEquals(6, cal.halfHoursLeft(BOB), "failed booking costs nothing");
    }

    @Test
    void partialOverlapIsRejectedAndNothingIsTaken() {
        cal.reserve(ALICE, 1, at("tuesday", "20:00"), 2);
        BookingException e = assertCode(ErrorCode.SLOT_TAKEN, () -> cal.reserve(BOB, 1, at("tuesday", "19:00"), 3));
        assertEquals("20:00", e.getDetails().get("time"), "reports the first clashing slot");
        assertNull(cal.whoHas(1, at("tuesday", "19:00")), "no half-made booking left behind");
        assertNull(cal.whoHas(1, at("tuesday", "19:30")));
        assertCode(ErrorCode.SLOT_TAKEN, () -> cal.reserve(BOB, 1, at("tuesday", "20:30"), 2));
        assertNull(cal.whoHas(1, at("tuesday", "21:00")));
    }

    @Test
    void adjacentBookingsAreFine() {
        cal.reserve(ALICE, 1, at("tuesday", "20:00"), 2); // 20:00-21:00
        cal.reserve(BOB, 1, at("tuesday", "19:00"), 2);   // 19:00-20:00
        cal.reserve(CAROL, 1, at("tuesday", "21:00"), 2); // 21:00-22:00
        assertTrue(cal.whoHas(1, at("tuesday", "19:30")).isUser(BOB));
        assertTrue(cal.whoHas(1, at("tuesday", "20:30")).isUser(ALICE));
        assertTrue(cal.whoHas(1, at("tuesday", "21:00")).isUser(CAROL));
    }

    @Test
    void bookingYourOwnSlotAgainSaysYouAlreadyHaveIt() {
        cal.reserve(ALICE, 1, at("tuesday", "20:00"), 1);
        BookingException e = assertCode(ErrorCode.SLOT_TAKEN, () -> cal.reserve(ALICE, 1, at("tuesday", "20:00"), 1));
        assertTrue(e.getMessage().startsWith("you already have"), e.getMessage());
        assertEquals(5, cal.halfHoursLeft(ALICE));
    }

    @Test
    void sameTimeInDifferentRoomsByDifferentPeopleIsFine() {
        cal.reserve(ALICE, 1, at("tuesday", "20:00"), 2);
        cal.reserve(BOB, 2, at("tuesday", "20:00"), 2);
        assertTrue(cal.whoHas(1, at("tuesday", "20:00")).isUser(ALICE));
        assertTrue(cal.whoHas(2, at("tuesday", "20:00")).isUser(BOB));
    }

    @Test
    void bookingsCanCrossMidnight() {
        cal.reserve(ALICE, 1, at("tuesday", "23:30"), 2);
        assertTrue(cal.whoHas(1, at("tuesday", "23:30")).isUser(ALICE));
        assertTrue(cal.whoHas(1, at("wednesday", "00:00")).isUser(ALICE));
    }

    @Test
    void bookingsCannotRunPastTheWeeklyReset() {
        assertCode(ErrorCode.OUT_OF_WEEK, () -> cal.reserve(ALICE, 1, at("monday", "19:00"), 2));
        assertCode(ErrorCode.OUT_OF_WEEK, () -> cal.reserve(ALICE, 1, at("monday", "18:30"), 3));
        assertNull(cal.whoHas(1, at("monday", "19:00")));
        cal.reserve(ALICE, 1, at("monday", "18:00"), 3);
        cal.reserve(BOB, 2, at("monday", "19:00"), 1);
        assertTrue(cal.whoHas(1, at("monday", "19:00")).isUser(ALICE));
    }

    @Test
    void cannotBookTimeThatHasPassed() {
        clock.setLocal("2026-12-09T12:10"); // wednesday 12:10
        assertCode(ErrorCode.SLOT_IN_PAST, () -> cal.reserve(ALICE, 1, at("wednesday", "11:30"), 1));
        assertCode(ErrorCode.SLOT_IN_PAST, () -> cal.reserve(ALICE, 1, at("tuesday", "20:00"), 1));
        assertCode(ErrorCode.SLOT_IN_PAST, () -> cal.reserve(ALICE, 1, at("monday", "19:30"), 1));
        cal.reserve(ALICE, 1, at("wednesday", "12:00"), 1);
        cal.reserve(ALICE, 1, at("wednesday", "12:30"), 1);
        cal.reserve(ALICE, 1, at("monday", "19:00"), 1);
        assertEquals(3, cal.halfHoursLeft(ALICE));
    }


    @Test
    void cancelFreesTheBookingAndGivesHoursBack() {
        cal.reserve(ALICE, 1, at("tuesday", "20:00"), 4);
        Calendar.CancelResult r = cal.cancel(ALICE, 1, at("tuesday", "20:00"));
        assertEquals(List.of(new Calendar.Range(1, at("tuesday", "20:00"), 4)), r.freed());
        assertEquals(6, r.halfHoursLeft());
        for (int i = 0; i < 4; i++)
            assertNull(cal.whoHas(1, at("tuesday", "20:00") + i));
    }

    @Test
    void cancelFromTheMiddleKeepsTheStart() {
        cal.reserve(ALICE, 1, at("tuesday", "20:00"), 4); // 20:00-22:00
        cal.cancel(ALICE, 1, at("tuesday", "21:00"));
        assertTrue(cal.whoHas(1, at("tuesday", "20:00")).isUser(ALICE));
        assertTrue(cal.whoHas(1, at("tuesday", "20:30")).isUser(ALICE));
        assertNull(cal.whoHas(1, at("tuesday", "21:00")));
        assertNull(cal.whoHas(1, at("tuesday", "21:30")));
        assertEquals(4, cal.halfHoursLeft(ALICE));
    }

    @Test
    void cancelStopsAtSomeoneElsesBooking() {
        cal.reserve(ALICE, 1, at("tuesday", "20:00"), 2);
        cal.reserve(BOB, 1, at("tuesday", "21:00"), 2);
        cal.cancel(ALICE, 1, at("tuesday", "20:00"));
        assertTrue(cal.whoHas(1, at("tuesday", "21:00")).isUser(BOB));
        assertTrue(cal.whoHas(1, at("tuesday", "21:30")).isUser(BOB));
        assertEquals(4, cal.halfHoursLeft(BOB));
    }

    @Test
    void cannotCancelSomeoneElsesBooking() {
        cal.reserve(ALICE, 1, at("tuesday", "20:00"), 2);
        assertCode(ErrorCode.NO_BOOKING, () -> cal.cancel(BOB, 1, at("tuesday", "20:00")));
        assertTrue(cal.whoHas(1, at("tuesday", "20:00")).isUser(ALICE));
    }

    @Test
    void cannotCancelAnEmptySlotOrTheWrongRoom() {
        assertCode(ErrorCode.NO_BOOKING, () -> cal.cancel(ALICE, 1, at("tuesday", "20:00")));
        cal.reserve(ALICE, 1, at("tuesday", "20:00"), 2);
        assertCode(ErrorCode.NO_BOOKING, () -> cal.cancel(ALICE, 2, at("tuesday", "20:00")));
        assertCode(ErrorCode.NO_BOOKING, () -> cal.cancel(ALICE, 1, at("tuesday", "19:30")));
        assertCode(ErrorCode.INVALID_ROOM, () -> cal.cancel(ALICE, 3, at("tuesday", "20:00")));
        assertEquals(4, cal.halfHoursLeft(ALICE));
    }

    @Test
    void cancellingTwiceFailsTheSecondTime() {
        cal.reserve(ALICE, 1, at("tuesday", "20:00"), 2);
        cal.cancel(ALICE, 1, at("tuesday", "20:00"));
        assertCode(ErrorCode.NO_BOOKING, () -> cal.cancel(ALICE, 1, at("tuesday", "20:00")));
        assertEquals(6, cal.halfHoursLeft(ALICE), "hours aren't refunded twice");
    }

    @Test
    void pastTimeCannotBeCancelledForAnHoursRefund() {
        cal.reserve(ALICE, 1, at("tuesday", "20:00"), 4); // 20:00-22:00
        clock.setLocal("2026-12-08T21:10");
        assertCode(ErrorCode.SLOT_IN_PAST, () -> cal.cancel(ALICE, 1, at("tuesday", "20:00")));
        cal.cancel(ALICE, 1, at("tuesday", "21:00"));
        assertEquals(4, cal.halfHoursLeft(ALICE), "the hour already used still counts");
    }

    @Test
    void cancelAllFreesUpcomingBookingsInBothRooms() {
        cal.reserve(ALICE, 1, at("tuesday", "20:00"), 2);
        cal.reserve(ALICE, 2, at("thursday", "10:00"), 1);
        cal.reserve(BOB, 1, at("tuesday", "21:00"), 2);
        Calendar.CancelResult r = cal.cancelAll(ALICE);
        assertEquals(2, r.freed().size());
        assertEquals(6, r.halfHoursLeft());
        assertNull(cal.whoHas(1, at("tuesday", "20:00")));
        assertNull(cal.whoHas(2, at("thursday", "10:00")));
        assertTrue(cal.whoHas(1, at("tuesday", "21:00")).isUser(BOB), "other people's bookings stay");
    }

    @Test
    void cancelAllKeepsPastBookings() {
        cal.reserve(ALICE, 1, at("tuesday", "10:00"), 2);
        cal.reserve(ALICE, 1, at("friday", "10:00"), 2);
        clock.setLocal("2026-12-09T09:00"); // wednesday
        Calendar.CancelResult r = cal.cancelAll(ALICE);
        assertEquals(List.of(new Calendar.Range(1, at("friday", "10:00"), 2)), r.freed());
        assertTrue(cal.whoHas(1, at("tuesday", "10:00")).isUser(ALICE));
        assertEquals(4, r.halfHoursLeft());
    }

    @Test
    void cancelAllWithNothingBookedFreesNothing() {
        Calendar.CancelResult r = cal.cancelAll(ALICE);
        assertTrue(r.freed().isEmpty());
        assertEquals(6, r.halfHoursLeft());
    }


    @Test
    void recordingDisplacesMembersInBothRoomsAndRefundsThem() {
        cal.reserve(ALICE, 1, at("saturday", "14:00"), 2);
        cal.reserve(BOB, 2, at("saturday", "15:00"), 2);
        cal.reserve(CAROL, 1, at("saturday", "18:00"), 2); // outside the recording
        Calendar.BlockResult r = cal.block(Holder.Type.RECORDING, List.of(1, 2), at("saturday", "14:00"), 3); // 14:00-15:30
        assertEquals(List.of(
                new Calendar.Displaced(ALICE, 1, at("saturday", "14:00"), 2),
                new Calendar.Displaced(BOB, 2, at("saturday", "15:00"), 1)), r.displaced());
        assertEquals(6, cal.halfHoursLeft(ALICE));
        assertEquals(5, cal.halfHoursLeft(BOB), "only the overlapping half hour is removed");
        assertTrue(cal.whoHas(2, at("saturday", "15:30")).isUser(BOB));
        assertTrue(cal.whoHas(1, at("saturday", "18:00")).isUser(CAROL));
        assertEquals(Holder.RECORDING, cal.whoHas(1, at("saturday", "14:00")));
        assertEquals(Holder.RECORDING, cal.whoHas(2, at("saturday", "15:00")));
    }

    @Test
    void displacedReportGroupsEachPersonsRun() {
        cal.reserve(ALICE, 1, at("saturday", "14:00"), 1);
        cal.reserve(BOB, 1, at("saturday", "14:30"), 1);
        cal.reserve(ALICE, 1, at("saturday", "15:00"), 1);
        Calendar.BlockResult r = cal.block(Holder.Type.CLOSED, List.of(1), at("saturday", "14:00"), 3);
        assertEquals(List.of(
                new Calendar.Displaced(ALICE, 1, at("saturday", "14:00"), 1),
                new Calendar.Displaced(BOB, 1, at("saturday", "14:30"), 1),
                new Calendar.Displaced(ALICE, 1, at("saturday", "15:00"), 1)), r.displaced());
    }

    @Test
    void nobodyCanBookOverABlock() {
        cal.block(Holder.Type.RECORDING, List.of(1, 2), at("saturday", "14:00"), 2);
        cal.block(Holder.Type.CLOSED, List.of(2), at("sunday", "14:00"), 2);
        BookingException e = assertCode(ErrorCode.SLOT_TAKEN, () -> cal.reserve(ALICE, 2, at("saturday", "14:30"), 1));
        assertEquals(Map.of("type", "recording"), e.getDetails().get("holder"));
        e = assertCode(ErrorCode.SLOT_TAKEN, () -> cal.reserve(ALICE, 2, at("sunday", "14:00"), 1));
        assertEquals(Map.of("type", "closed"), e.getDetails().get("holder"));
        cal.reserve(ALICE, 1, at("sunday", "14:00"), 1); // closing room 2 leaves room 1 open
    }

    @Test
    void unblockRemovesOnlyThatBlock() {
        cal.block(Holder.Type.RECORDING, List.of(1, 2), at("saturday", "14:00"), 2);
        cal.block(Holder.Type.CLOSED, List.of(1), at("saturday", "15:00"), 2);
        List<Calendar.Range> freed = cal.unblock(Holder.Type.RECORDING, List.of(1, 2), at("saturday", "14:00"));
        assertEquals(2, freed.size());
        assertNull(cal.whoHas(1, at("saturday", "14:00")));
        assertNull(cal.whoHas(2, at("saturday", "14:30")));
        assertEquals(Holder.CLOSED, cal.whoHas(1, at("saturday", "15:00")), "stops at a different block");
    }

    @Test
    void unblockWithNothingThereFails() {
        assertCode(ErrorCode.NO_BLOCK, () -> cal.unblock(Holder.Type.RECORDING, List.of(1, 2), at("saturday", "14:00")));
        cal.block(Holder.Type.CLOSED, List.of(1), at("saturday", "14:00"), 2);
        assertCode(ErrorCode.NO_BLOCK, () -> cal.unblock(Holder.Type.RECORDING, List.of(1, 2), at("saturday", "14:00")));
        assertCode(ErrorCode.NO_BLOCK, () -> cal.unblock(Holder.Type.CLOSED, List.of(2), at("saturday", "14:00")));
        cal.reserve(ALICE, 2, at("sunday", "14:00"), 1);
        assertCode(ErrorCode.NO_BLOCK, () -> cal.unblock(Holder.Type.CLOSED, List.of(2), at("sunday", "14:00")));
        assertTrue(cal.whoHas(2, at("sunday", "14:00")).isUser(ALICE), "unblock never removes members");
    }

    @Test
    void blockChecksItsArguments() {
        assertCode(ErrorCode.OUT_OF_WEEK, () -> cal.block(Holder.Type.RECORDING, List.of(1, 2), at("monday", "19:00"), 2));
        assertCode(ErrorCode.INVALID_DURATION, () -> cal.block(Holder.Type.RECORDING, List.of(1, 2), at("monday", "19:00"), 0));
        assertCode(ErrorCode.INVALID_ROOM, () -> cal.block(Holder.Type.CLOSED, List.of(3), at("monday", "19:00"), 1));
        assertThrows(IllegalArgumentException.class, () -> cal.block(Holder.Type.USER, List.of(1), 0, 1));
        assertNull(cal.whoHas(1, at("monday", "19:00")));
    }

    @Test
    void blockCanCoverTheWholeWeek() {
        cal.reserve(ALICE, 1, at("tuesday", "20:00"), 1);
        Calendar.BlockResult r = cal.block(Holder.Type.CLOSED, List.of(1, 2), 0, Slots.SLOTS_PER_WEEK);
        assertEquals(1, r.displaced().size());
        assertEquals(Holder.CLOSED, cal.whoHas(2, 335));
    }


    @Test
    void everythingClearsAtMonday1930() {
        cal.reserve(ALICE, 1, at("monday", "16:30"), 6); // 16:30-19:30
        cal.block(Holder.Type.RECORDING, List.of(1, 2), at("sunday", "12:00"), 2);
        clock.setLocal("2026-12-14T19:29:59");
        assertEquals(0, cal.halfHoursLeft(ALICE), "still last week");
        assertTrue(cal.whoHas(1, at("monday", "19:00")).isUser(ALICE));

        clock.setLocal("2026-12-14T19:30");
        assertEquals(6, cal.halfHoursLeft(ALICE), "new week: hours are back");
        assertNull(cal.whoHas(1, at("monday", "19:00")));
        assertNull(cal.whoHas(1, at("sunday", "12:00")));
        cal.reserve(ALICE, 1, at("monday", "19:30"), 1);
    }

    @Test
    void resetClearsEverythingNow() {
        cal.reserve(ALICE, 1, at("tuesday", "20:00"), 2);
        cal.block(Holder.Type.CLOSED, List.of(2), at("tuesday", "20:00"), 2);
        cal.reset();
        for (Holder[] room : cal.snapshot())
            for (Holder h : room)
                assertNull(h);
        assertEquals(6, cal.halfHoursLeft(ALICE));
    }

    @Test
    void snapshotIsACopy() {
        cal.reserve(ALICE, 1, at("tuesday", "20:00"), 1);
        Holder[][] snap = cal.snapshot();
        snap[0][at("tuesday", "20:00")] = null;
        assertTrue(cal.whoHas(1, at("tuesday", "20:00")).isUser(ALICE));
        assertEquals(2, snap.length);
        assertEquals(336, snap[1].length);
    }

    @Test
    void weekStartFollowsTheClock() {
        assertEquals("2026-12-07T19:30", cal.getWeekStart().toString());
        clock.setLocal("2026-12-15T08:00");
        assertEquals("2026-12-14T19:30", cal.getWeekStart().toString());
        assertFalse(cal.currentIndex() < 0);
    }
}
