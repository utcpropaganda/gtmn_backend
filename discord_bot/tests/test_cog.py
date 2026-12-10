"""Bot commands with a fake backend: what gets sent to the backend and what people see."""
import asyncio
from unittest.mock import MagicMock

import discord
import pytest

from backend import BackendError, BackendUnavailable
from conftest import ALICE_ID, BOB_ID, FakeCtx, FakeMember, run
from reservations_cog import HELP_TEXT, PREFIX


def slot_taken(holder, day="tuesday", time="20:00"):
    return BackendError(409, "SLOT_TAKEN", "room 1 is already reserved", {"holder": holder, "day": day, "time": time})


# ---------------------------------------------------------------- permissions

MEMBER_COMMANDS = [
    ("reserve", ("1", "tuesday", "8pm", "1")),
    ("cancel", ("1", "tuesday", "8pm")),
    ("cancel", ("all",)),
    ("whohas", ("1", "tuesday", "8pm")),
    ("hours", ()),
    ("display", ()),
    ("phelp", ()),
]
ADMIN_COMMANDS = [
    ("record", ("saturday", "2pm", "2")),
    ("unrecord", ("saturday", "2pm")),
    ("close", ("1", "sunday", "10am", "4")),
    ("unclose", ("1", "sunday", "10am")),
    ("clear", ()),
]


@pytest.mark.parametrize("name,args", MEMBER_COMMANDS)
async def test_people_without_the_access_role_are_ignored(cog, backend, outsider, name, args):
    ctx = await run(cog, name, FakeCtx(outsider), *args)
    assert ctx.sent == []
    assert not any(getattr(backend, m).called for m in ("reserve", "cancel", "cancel_all", "who_has", "hours", "schedule"))


@pytest.mark.parametrize("name,args", ADMIN_COMMANDS)
async def test_officer_commands_ignore_regular_members(cog, backend, alice, name, args):
    ctx = await run(cog, name, FakeCtx(alice), *args)
    assert ctx.sent == []
    assert not any(getattr(backend, m).called for m in ("record", "unrecord", "close_room", "unclose_room", "reset"))


async def test_dm_users_without_roles_are_ignored(cog, backend):
    dm_user = MagicMock(spec=["id", "mention"])   # a discord.User has no get_role
    dm_user.id, dm_user.mention = 5, "<@5>"
    ctx = await run(cog, "reserve", FakeCtx(dm_user), "1", "tuesday", "8pm", "1")
    assert ctx.sent == []
    backend.reserve.assert_not_called()


# ---------------------------------------------------------------- reserve

async def test_reserve_success(cog, backend, alice):
    backend.reserve.return_value = {"room": 1, "day": "tuesday", "time": "19:30", "endTime": "21:00",
                                    "duration": 1.5, "hoursLeft": 1.5}
    ctx = await run(cog, "reserve", FakeCtx(alice), "1", "Tuesday", "7:30pm", "1.5")
    backend.reserve.assert_awaited_once_with(ALICE_ID, 1, "tuesday", "19:30", 1.5)
    assert ctx.text == "<@1489290466573947033> reserved room 1 on tuesday from 7:30pm to 9pm. You have 1.5 hours left this week."


async def test_reserve_accepts_pr_prefix_and_short_days(cog, backend, alice):
    backend.reserve.return_value = {"room": 2, "day": "friday", "time": "12:00", "endTime": "12:30",
                                    "duration": 0.5, "hoursLeft": 2.5}
    await run(cog, "reserve", FakeCtx(alice), "pr2", "fri", "12pm", ".5")
    backend.reserve.assert_awaited_once_with(ALICE_ID, 2, "friday", "12:00", 0.5)


@pytest.mark.parametrize("args", [(), ("1",), ("1", "tuesday"), ("1", "tuesday", "8pm")])
async def test_reserve_missing_arguments_shows_usage(cog, backend, alice, args):
    ctx = await run(cog, "reserve", FakeCtx(alice), *args)
    assert f"format for {PREFIX}reserve is" in ctx.text
    backend.reserve.assert_not_called()


@pytest.mark.parametrize("args,expected", [
    (("one", "tuesday", "8pm", "1"), "<roomNumber>"),
    (("1.5", "tuesday", "8pm", "1"), "<roomNumber>"),
    (("1", "funday", "8pm", "1"), "<day>"),
    (("1", "tuesday", "8", "1"), "<startTime>"),
    (("1", "tuesday", "25:00", "1"), "isn't a real time"),
    (("1", "tuesday", "13pm", "1"), "isn't a real time"),
    (("1", "tuesday", "8pm", "two"), "<duration>"),
    (("1", "tuesday", "8pm", "nan"), "<duration>"),
])
async def test_reserve_unparseable_input_never_reaches_the_backend(cog, backend, alice, args, expected):
    ctx = await run(cog, "reserve", FakeCtx(alice), *args)
    assert expected in ctx.text
    backend.reserve.assert_not_called()


@pytest.mark.parametrize("code,message,expected", [
    ("INVALID_ROOM", "room must be 1 or 2", "room must be 1 or 2"),
    ("INVALID_TIME", "times must be on the hour or half hour (HH:00 or HH:30)", "on the hour or half hour"),
    ("INVALID_DURATION", "duration can be at most 3 hours", "at most 3 hours"),
    ("INVALID_DURATION", "duration must be more than 0", "more than 0"),
    ("OUT_OF_WEEK", "bookings can't run past the weekly reset at monday 19:30", "monday 7:30pm"),
    ("SLOT_IN_PAST", "tuesday 20:00 has already passed this week", "tuesday 8pm has already passed"),
])
async def test_reserve_shows_backend_rule_errors_with_12_hour_times(cog, backend, alice, code, message, expected):
    backend.reserve.side_effect = BackendError(400, code, message)
    ctx = await run(cog, "reserve", FakeCtx(alice), "1", "tuesday", "8pm", "1")
    assert expected in ctx.text
    assert ctx.text.startswith(alice.mention)


async def test_reserve_out_of_range_values_are_left_to_the_backend(cog, backend, alice):
    backend.reserve.side_effect = BackendError(400, "INVALID_DURATION", "duration can be at most 3 hours")
    await run(cog, "reserve", FakeCtx(alice), "3", "tuesday", "8:15pm", "5")
    backend.reserve.assert_awaited_once_with(ALICE_ID, 3, "tuesday", "20:15", 5.0)


async def test_reserve_taken_by_someone_else_names_them(cog, backend, alice):
    backend.reserve.side_effect = slot_taken({"type": "user", "discordId": str(BOB_ID)})
    ctx = await run(cog, "reserve", FakeCtx(alice), "1", "tuesday", "8pm", "1")
    assert ctx.text == "<@1489290466573947033> tuesday 8pm is already reserved by bob"


async def test_reserve_taken_by_unknown_user_fetches_their_name(cog, backend, bot, alice):
    backend.reserve.side_effect = slot_taken({"type": "user", "discordId": "424242"})
    ctx = await run(cog, "reserve", FakeCtx(alice), "1", "tuesday", "8pm", "1")
    bot.fetch_user.assert_awaited_once_with(424242)
    assert "fetched-user" in ctx.text


async def test_reserve_taken_by_deleted_user_still_answers(cog, backend, bot, alice):
    bot.fetch_user.side_effect = discord.NotFound(MagicMock(status=404, reason="nf"), "unknown user")
    backend.reserve.side_effect = slot_taken({"type": "user", "discordId": "424242"})
    ctx = await run(cog, "reserve", FakeCtx(alice), "1", "tuesday", "8pm", "1")
    assert "user 424242" in ctx.text


async def test_reserve_taken_by_yourself(cog, backend, alice):
    backend.reserve.side_effect = slot_taken({"type": "user", "discordId": str(ALICE_ID)})
    ctx = await run(cog, "reserve", FakeCtx(alice), "1", "tuesday", "8pm", "1")
    assert "you already have that room at tuesday 8pm" in ctx.text


async def test_reserve_over_a_recording_or_closure(cog, backend, alice):
    backend.reserve.side_effect = slot_taken({"type": "recording"}, "saturday", "14:00")
    ctx = await run(cog, "reserve", FakeCtx(alice), "1", "saturday", "2pm", "1")
    assert "recording session (saturday 2pm)" in ctx.text
    backend.reserve.side_effect = slot_taken({"type": "closed"}, "sunday", "10:30")
    ctx = await run(cog, "reserve", FakeCtx(alice), "1", "sunday", "10:30am", "1")
    assert "closed at sunday 10:30am" in ctx.text


async def test_reserve_without_enough_hours(cog, backend, alice):
    backend.reserve.side_effect = BackendError(409, "NOT_ENOUGH_HOURS", "you only have 0.5 hours left", {"hoursLeft": 0.5})
    ctx = await run(cog, "reserve", FakeCtx(alice), "1", "tuesday", "8pm", "2")
    assert "you only have 0.5 hours left this week" in ctx.text


async def test_backend_down_gives_a_friendly_message(cog, backend, alice):
    backend.reserve.side_effect = BackendUnavailable("connection refused")
    ctx = await run(cog, "reserve", FakeCtx(alice), "1", "tuesday", "8pm", "1")
    assert "isn't responding" in ctx.text


async def test_wrong_api_key_is_reported(cog, backend, alice):
    backend.reserve.side_effect = BackendError(401, "UNAUTHORIZED", "missing or wrong X-Api-Key header")
    ctx = await run(cog, "reserve", FakeCtx(alice), "1", "tuesday", "8pm", "1")
    assert "API key" in ctx.text


async def test_two_people_reserving_at_once_each_get_their_own_answer(cog, backend, alice):
    """The bot must not mix up replies when commands run concurrently."""
    bob = FakeMember(BOB_ID, "bob", roles=[111])

    async def fake_reserve(uid, room, day, time, duration):
        await asyncio.sleep(0.01)
        if uid == ALICE_ID:
            return {"room": 1, "day": day, "time": time, "endTime": "21:00", "duration": 1, "hoursLeft": 2}
        raise slot_taken({"type": "user", "discordId": str(ALICE_ID)})

    backend.reserve.side_effect = fake_reserve
    ctx_a, ctx_b = FakeCtx(alice), FakeCtx(bob)
    await asyncio.gather(run(cog, "reserve", ctx_a, "1", "tuesday", "8pm", "1"),
                         run(cog, "reserve", ctx_b, "1", "tuesday", "8pm", "1"))
    assert "reserved room 1" in ctx_a.text
    assert ctx_b.text.startswith(bob.mention) and "already reserved by" in ctx_b.text


# ---------------------------------------------------------------- cancel

async def test_cancel_success(cog, backend, alice):
    backend.cancel.return_value = {"freed": [{"room": 1}], "hoursLeft": 3.0}
    ctx = await run(cog, "cancel", FakeCtx(alice), "1", "tuesday", "8pm")
    backend.cancel.assert_awaited_once_with(ALICE_ID, 1, "tuesday", "20:00")
    assert "cancelled room 1 from tuesday 8pm" in ctx.text and "3 hours left" in ctx.text


async def test_cancel_something_you_dont_have(cog, backend, alice):
    backend.cancel.side_effect = BackendError(404, "NO_BOOKING", "you don't have room 1 reserved at tuesday 20:00")
    ctx = await run(cog, "cancel", FakeCtx(alice), "1", "tuesday", "8pm")
    assert "you don't have room 1 reserved at tuesday 8pm" in ctx.text


@pytest.mark.parametrize("word", ["all", "ALL", " All "])
async def test_cancel_all(cog, backend, alice, word):
    backend.cancel_all.return_value = {"freed": [{"room": 1}, {"room": 2}], "hoursLeft": 3.0}
    ctx = await run(cog, "cancel", FakeCtx(alice), word)
    backend.cancel_all.assert_awaited_once_with(ALICE_ID)
    backend.cancel.assert_not_called()
    assert "cancelled all of your upcoming reservations" in ctx.text


async def test_cancel_all_with_nothing_booked(cog, backend, alice):
    backend.cancel_all.return_value = {"freed": [], "hoursLeft": 3.0}
    ctx = await run(cog, "cancel", FakeCtx(alice), "all")
    assert "don't have any upcoming reservations" in ctx.text


@pytest.mark.parametrize("args", [(), ("1",), ("1", "tuesday")])
async def test_cancel_missing_arguments(cog, backend, alice, args):
    ctx = await run(cog, "cancel", FakeCtx(alice), *args)
    assert "format for" in ctx.text
    backend.cancel.assert_not_called()


async def test_cancel_bad_input(cog, backend, alice):
    ctx = await run(cog, "cancel", FakeCtx(alice), "x", "tuesday", "8pm")
    assert "<roomNumber>" in ctx.text
    backend.cancel.assert_not_called()


# ---------------------------------------------------------------- whohas / hours / display

async def test_whohas_free(cog, backend, alice):
    backend.who_has.return_value = {"room": 1, "day": "tuesday", "time": "20:00", "holder": None}
    ctx = await run(cog, "whohas", FakeCtx(alice), "1", "tuesday", "8pm")
    backend.who_has.assert_awaited_once_with(1, "tuesday", "20:00")
    assert "no one has room 1 reserved at tuesday 8pm" in ctx.text


@pytest.mark.parametrize("holder,expected", [
    ({"type": "user", "discordId": str(BOB_ID)}, "bob has room 1 at tuesday 8pm"),
    ({"type": "user", "discordId": str(ALICE_ID)}, "you have room 1 at tuesday 8pm"),
    ({"type": "recording"}, "a recording session has room 1"),
    ({"type": "closed"}, "room 1 is closed at tuesday 8pm"),
])
async def test_whohas_holders(cog, backend, alice, holder, expected):
    backend.who_has.return_value = {"room": 1, "day": "tuesday", "time": "20:00", "holder": holder}
    ctx = await run(cog, "whohas", FakeCtx(alice), "1", "tuesday", "8pm")
    assert expected in ctx.text


async def test_whohas_bad_input(cog, backend, alice):
    ctx = await run(cog, "whohas", FakeCtx(alice), "1", "tuesday")
    assert "format for" in ctx.text
    ctx = await run(cog, "whohas", FakeCtx(alice), "1", "someday", "8pm")
    assert "<day>" in ctx.text
    backend.who_has.assert_not_called()


async def test_hours(cog, backend, alice):
    backend.hours.return_value = {"discordId": str(ALICE_ID), "hoursLeft": 2.5, "hoursUsed": 0.5}
    ctx = await run(cog, "hours", FakeCtx(alice))
    backend.hours.assert_awaited_once_with(ALICE_ID)
    assert "you have 2.5 hours left" in ctx.text


async def test_display_sends_a_png(cog, backend, alice):
    backend.schedule.return_value = {"rooms": {"1": [None] * 336, "2": [None] * 336}}
    ctx = await run(cog, "display", FakeCtx(alice))
    content, kwargs = ctx.sent[0]
    assert content == alice.mention
    file = kwargs["file"]
    assert isinstance(file, discord.File) and file.filename == "schedule.png"
    assert file.fp.read(8) == b"\x89PNG\r\n\x1a\n"


async def test_display_when_backend_is_down(cog, backend, alice):
    backend.schedule.side_effect = BackendUnavailable("down")
    ctx = await run(cog, "display", FakeCtx(alice))
    assert "isn't responding" in ctx.text


async def test_phelp_uses_the_real_prefix(cog, alice):
    ctx = await run(cog, "phelp", FakeCtx(alice))
    assert ctx.text.startswith("Here are the available commands")
    assert "!reserve" not in HELP_TEXT, "the old help text said ! but the prefix is >"
    assert f"{PREFIX}reserve" in HELP_TEXT
    assert "raid" not in HELP_TEXT, "raid/unraid were listed but never existed"


# ---------------------------------------------------------------- officers

async def test_record_announces_displaced_members(cog, backend, officer):
    backend.record.return_value = {"displaced": [
        {"discordId": str(ALICE_ID), "room": 1, "day": "saturday", "time": "14:00", "duration": 1.0},
        {"discordId": str(BOB_ID), "room": 2, "day": "saturday", "time": "14:30", "duration": 0.5}]}
    ctx = await run(cog, "record", FakeCtx(officer), "saturday", "2pm", "2")
    backend.record.assert_awaited_once_with("saturday", "14:00", 2.0)
    assert "recording session booked (both rooms) on saturday 2pm for 2 hours" in ctx.text
    assert f"<@{ALICE_ID}> room 1, saturday 2pm (1 hours, refunded)" in ctx.text
    assert f"<@{BOB_ID}> room 2, saturday 2:30pm (0.5 hours, refunded)" in ctx.text


async def test_record_with_nobody_displaced_sends_one_message(cog, backend, officer):
    backend.record.return_value = {"displaced": []}
    ctx = await run(cog, "record", FakeCtx(officer), "saturday", "2pm", "2")
    assert len(ctx.sent) == 1


async def test_record_errors(cog, backend, officer):
    ctx = await run(cog, "record", FakeCtx(officer), "saturday")
    assert "format for" in ctx.text
    backend.record.side_effect = BackendError(400, "OUT_OF_WEEK", "blocks can't run past the weekly reset at monday 19:30")
    ctx = await run(cog, "record", FakeCtx(officer), "monday", "7pm", "2")
    assert "monday 7:30pm" in ctx.text


async def test_unrecord(cog, backend, officer):
    backend.unrecord.return_value = {"freed": [{"room": 1}]}
    ctx = await run(cog, "unrecord", FakeCtx(officer), "saturday", "2pm")
    backend.unrecord.assert_awaited_once_with("saturday", "14:00")
    assert "cancelled" in ctx.text
    backend.unrecord.side_effect = BackendError(404, "NO_BLOCK", "there is no recording session starting at saturday 14:00")
    ctx = await run(cog, "unrecord", FakeCtx(officer), "saturday", "2pm")
    assert "no recording session starting at saturday 2pm" in ctx.text


async def test_close_and_unclose(cog, backend, officer):
    backend.close_room.return_value = {"displaced": []}
    ctx = await run(cog, "close", FakeCtx(officer), "2", "sunday", "10am", "4")
    backend.close_room.assert_awaited_once_with(2, "sunday", "10:00", 4.0)
    assert "room 2 closed on sunday 10am for 4 hours" in ctx.text
    backend.unclose_room.return_value = {"freed": []}
    ctx = await run(cog, "unclose", FakeCtx(officer), "2", "sunday", "10am")
    backend.unclose_room.assert_awaited_once_with(2, "sunday", "10:00")
    assert "room 2 reopened" in ctx.text


async def test_close_needs_all_arguments(cog, backend, officer):
    ctx = await run(cog, "close", FakeCtx(officer), "2", "sunday", "10am")
    assert "format for" in ctx.text
    backend.close_room.assert_not_called()


async def test_clear_confirmed(cog, backend, bot, officer):
    bot.wait_for.return_value = MagicMock(content="yes")
    ctx = await run(cog, "clear", FakeCtx(officer))
    backend.reset.assert_awaited_once()
    assert "schedule cleared" in ctx.text


async def test_clear_declined(cog, backend, bot, officer):
    bot.wait_for.return_value = MagicMock(content="no way")
    ctx = await run(cog, "clear", FakeCtx(officer))
    backend.reset.assert_not_called()
    assert "clear cancelled" in ctx.text


async def test_clear_timeout(cog, backend, bot, officer):
    bot.wait_for.side_effect = asyncio.TimeoutError()
    ctx = await run(cog, "clear", FakeCtx(officer))
    backend.reset.assert_not_called()
    assert "timed out" in ctx.text


async def test_clear_only_listens_to_the_officer_in_the_same_channel(cog, bot, officer):
    bot.wait_for.return_value = MagicMock(content="no")
    ctx = FakeCtx(officer)
    await run(cog, "clear", ctx)
    check = bot.wait_for.call_args.kwargs["check"]
    assert check(MagicMock(author=officer, channel=ctx.channel))
    assert not check(MagicMock(author=FakeMember(1, "x"), channel=ctx.channel))
    assert not check(MagicMock(author=officer, channel=object()))


async def test_give_and_remove_access(cog, officer):
    member = FakeMember(42, "newbie")
    ctx = await run(cog, "give_access", FakeCtx(officer), member)
    assert 111 in member.roles and "now has practice room access" in ctx.text
    ctx = await run(cog, "give_access", FakeCtx(officer), member)
    assert "already has access" in ctx.text
    ctx = await run(cog, "remove_access", FakeCtx(officer), member)
    assert 111 not in member.roles and "no longer has" in ctx.text
    ctx = await run(cog, "remove_access", FakeCtx(officer), member)
    assert "doesn't have practice room access" in ctx.text


async def test_access_commands_need_a_member(cog, officer, alice):
    ctx = await run(cog, "give_access", FakeCtx(officer))
    assert "format for" in ctx.text
    target = FakeMember(42, "x")
    ctx = await run(cog, "give_access", FakeCtx(alice), target)   # not an officer
    assert ctx.sent == [] and 111 not in target.roles
