"""
    GTMN_API_KEY=dev-key ./mvnw spring-boot:run          (in gtmn_scheduler/, with GTMN_STATE_FILE= )
    GTMN_LIVE_BACKEND_URL=http://localhost:8080 GTMN_API_KEY=dev-key pytest -m live
"""
import asyncio
import os
from datetime import datetime
from unittest.mock import AsyncMock, MagicMock
from zoneinfo import ZoneInfo

import pytest

from backend import BackendClient, BackendError
from conftest import ACCESS_ROLE, ADMIN_ROLE, FakeCtx, FakeMember
from parsing import DAYS, format_time_12h
from reservations_cog import Reservations

URL = os.getenv("GTMN_LIVE_BACKEND_URL")
KEY = os.getenv("GTMN_API_KEY", "")

pytestmark = [
    pytest.mark.live,
    pytest.mark.skipif(not URL, reason="set GTMN_LIVE_BACKEND_URL to run against a real backend"),
]

ALICE = 1489290466573947033
BOB = 222222222222222222


def current_index() -> int:
    now = datetime.now(ZoneInfo("America/New_York"))
    raw = now.weekday() * 48 + now.hour * 2 + (1 if now.minute >= 30 else 0)
    return (raw - 39) % 336


def label(index: int):
    raw = (index + 39) % 336
    minutes = (raw % 48) * 30
    return DAYS[raw // 48], f"{minutes // 60:02d}:{minutes % 60:02d}"


def future_slot(slots_needed: int) -> int:
    start = current_index() + 2
    if start + slots_needed > 336:
        pytest.skip("too close to the monday 7:30pm reset to run this test")
    return start


@pytest.fixture
async def api():
    async with BackendClient(URL, KEY, timeout=15) as client:
        await client.reset()
        yield client


async def test_wrong_key_is_rejected():
    async with BackendClient(URL, "definitely-wrong", timeout=15) as client:
        with pytest.raises(BackendError) as info:
            await client.schedule()
    assert info.value.code == "UNAUTHORIZED"


async def test_member_flow(api):
    start = future_slot(4)
    day, time = label(start)
    res = await api.reserve(ALICE, 1, day, time, 1.5)
    assert res["hoursLeft"] == 1.5 and res["day"] == day and res["time"] == time

    assert (await api.hours(ALICE))["hoursLeft"] == 1.5
    who = await api.who_has(1, *label(start + 2))
    assert who["holder"] == {"type": "user", "discordId": str(ALICE)}

    sched = await api.schedule()
    assert len(sched["rooms"]["1"]) == 336
    assert sched["rooms"]["1"][start] == {"type": "user", "discordId": str(ALICE)}
    assert sched["rooms"]["2"][start] is None

    with pytest.raises(BackendError) as info:
        await api.reserve(BOB, 1, *label(start + 1), 1)
    assert info.value.code == "SLOT_TAKEN"
    assert info.value.details["holder"]["discordId"] == str(ALICE)

    freed = await api.cancel(ALICE, 1, day, time)
    assert freed["hoursLeft"] == 3.0
    assert (await api.who_has(1, day, time))["holder"] is None


@pytest.mark.parametrize("room,duration,time_override,code", [
    (3, 1, None, "INVALID_ROOM"),
    (0, 1, None, "INVALID_ROOM"),
    (1, 0, None, "INVALID_DURATION"),
    (1, 3.5, None, "INVALID_DURATION"),
    (1, 0.25, None, "INVALID_DURATION"),
    (1, -1, None, "INVALID_DURATION"),
    (1, 1, "20:15", "INVALID_TIME"),
])
async def test_bad_values_get_the_right_error(api, room, duration, time_override, code):
    day, time = label(future_slot(2))
    with pytest.raises(BackendError) as info:
        await api.reserve(ALICE, room, day, time_override or time, duration)
    assert info.value.status == 400 and info.value.code == code


async def test_past_slots_are_refused(api):
    now = current_index()
    if now == 0:
        pytest.skip("the week just started; nothing is in the past yet")
    with pytest.raises(BackendError) as info:
        await api.reserve(ALICE, 1, *label(now - 1), 0.5)
    assert info.value.code == "SLOT_IN_PAST"


async def test_not_enough_hours(api):
    start = future_slot(8)
    await api.reserve(ALICE, 1, *label(start), 2.5)
    with pytest.raises(BackendError) as info:
        await api.reserve(ALICE, 2, *label(start), 1)
    assert info.value.code == "NOT_ENOUGH_HOURS"
    assert info.value.details["hoursLeft"] == 0.5


async def test_twenty_five_people_booking_the_same_slot_at_once(api):
    day, time = label(future_slot(2))
    results = await asyncio.gather(
        *(api.reserve(10_000 + i, 1, day, time, 1) for i in range(25)), return_exceptions=True)
    wins = [r for r in results if isinstance(r, dict)]
    losses = [r for r in results if isinstance(r, BackendError)]
    assert len(wins) == 1
    assert len(losses) == 24 and all(e.code == "SLOT_TAKEN" for e in losses)


async def test_one_person_spamming_bookings_gets_exactly_three_hours(api):
    start = future_slot(12)
    results = await asyncio.gather(
        *(api.reserve(ALICE, 1 + i % 2, *label(start + i), 0.5) for i in range(12)), return_exceptions=True)
    assert sum(isinstance(r, dict) for r in results) == 6
    assert all(e.code == "NOT_ENOUGH_HOURS" for e in results if isinstance(e, BackendError))
    assert (await api.hours(ALICE))["hoursLeft"] == 0


async def test_double_cancel_refunds_once(api):
    day, time = label(future_slot(2))
    await api.reserve(ALICE, 1, day, time, 1)
    results = await asyncio.gather(*(api.cancel(ALICE, 1, day, time) for _ in range(8)), return_exceptions=True)
    assert sum(isinstance(r, dict) for r in results) == 1
    assert (await api.hours(ALICE))["hoursLeft"] == 3.0


async def test_recording_displaces_and_refunds(api):
    start = future_slot(4)
    day, time = label(start)
    await api.reserve(ALICE, 1, day, time, 1)
    await api.reserve(BOB, 2, *label(start + 1), 1)
    res = await api.record(day, time, 1)
    assert {d["discordId"] for d in res["displaced"]} == {str(ALICE), str(BOB)}
    assert (await api.hours(ALICE))["hoursLeft"] == 3.0
    assert (await api.hours(BOB))["hoursLeft"] == 2.5   # only the overlapping half hour is refunded
    await api.unrecord(day, time)
    with pytest.raises(BackendError) as info:
        await api.unrecord(day, time)
    assert info.value.code == "NO_BLOCK"


async def test_bot_commands_end_to_end(api):
    bot = MagicMock()
    bot.get_user = MagicMock(side_effect=lambda uid: MagicMock(display_name="alice") if uid == ALICE else None)
    bot.fetch_user = AsyncMock(return_value=MagicMock(display_name="someone"))
    cog = Reservations(bot, api, ACCESS_ROLE, ADMIN_ROLE)
    alice = FakeMember(ALICE, "alice", roles=[ACCESS_ROLE])
    bob = FakeMember(BOB, "bob", roles=[ACCESS_ROLE])

    day, time = label(future_slot(3))
    typed_time = format_time_12h(time)

    ctx = FakeCtx(alice)
    await cog.reserve.callback(cog, ctx, "1", day, typed_time, "1")
    assert "reserved room 1" in ctx.text, ctx.text

    ctx = FakeCtx(bob)
    await cog.reserve.callback(cog, ctx, "1", day, typed_time, "1")
    assert "already reserved by alice" in ctx.text, ctx.text

    ctx = FakeCtx(bob)
    await cog.whohas.callback(cog, ctx, "1", day, typed_time)
    assert "alice has room 1" in ctx.text, ctx.text

    ctx = FakeCtx(alice)
    await cog.hours.callback(cog, ctx)
    assert "you have 2 hours left" in ctx.text, ctx.text

    ctx = FakeCtx(alice)
    await cog.display.callback(cog, ctx)
    assert ctx.sent[0][1]["file"].filename == "schedule.png"

    ctx = FakeCtx(alice)
    await cog.cancel.callback(cog, ctx, "all")
    assert "cancelled all" in ctx.text, ctx.text

    ctx = FakeCtx(alice)
    await cog.reserve.callback(cog, ctx, "5", day, typed_time, "1")
    assert "room must be 1 or 2" in ctx.text, ctx.text
