"""The bot's commands. Each one checks permissions, parses what was typed, calls the
backend, and turns the answer (or error) into a message."""
import asyncio
import logging
import os
from typing import Optional

import discord
from discord.ext import commands

from backend import BackendClient, BackendError, BackendUnavailable
from parsing import (ParseError, format_hours, format_time_12h, humanize_times, parse_day,
                     parse_duration, parse_room, parse_time)
from schedule_image import render_schedule

log = logging.getLogger(__name__)

PREFIX = ">"
LEGEND_FILE = "calendarcolorlegend.png"

HELP_TEXT = f"""Here are the available commands:
\t{PREFIX}reserve <roomNumber> <day> <startTime> <duration>: Reserve a room, e.g. `{PREFIX}reserve 1 tuesday 7:30pm 1.5`
\t{PREFIX}cancel <roomNumber> <day> <startTime>: Cancel your reservation from that time on
\t{PREFIX}cancel all: Cancel all of your upcoming reservations
\t{PREFIX}display: Show this week's schedule
\t{PREFIX}whohas <roomNumber> <day> <time>: See who has a room at a given time
\t{PREFIX}hours: See how many hours you can still reserve this week (3 per week, resets monday 7:30pm)
\t{PREFIX}record <day> <startTime> <duration>: Book both rooms for a recording session (officers only)
\t{PREFIX}unrecord <day> <startTime>: Cancel a recording session (officers only)
\t{PREFIX}close <roomNumber> <day> <startTime> <duration>: Close a room for an event (officers only)
\t{PREFIX}unclose <roomNumber> <day> <startTime>: Reopen a closed room (officers only)
\t{PREFIX}clear: Clear the whole schedule (officers only)
\t{PREFIX}give_access <@user> / {PREFIX}remove_access <@user>: Manage practice room access (officers only)
\t{PREFIX}phelp: Show this message
What the display colors mean:"""

USAGE = {
    "reserve": f"{PREFIX}reserve <roomNumber> <day> <startTime> <duration>",
    "cancel": f"{PREFIX}cancel <roomNumber> <day> <startTime>  or  {PREFIX}cancel all",
    "whohas": f"{PREFIX}whohas <roomNumber> <day> <startTime>",
    "record": f"{PREFIX}record <day> <startTime> <duration>",
    "unrecord": f"{PREFIX}unrecord <day> <startTime>",
    "close": f"{PREFIX}close <roomNumber> <day> <startTime> <duration>",
    "unclose": f"{PREFIX}unclose <roomNumber> <day> <startTime>",
    "give_access": f"{PREFIX}give_access <@user>",
    "remove_access": f"{PREFIX}remove_access <@user>",
}


def _when(day: str, time: str) -> str:
    return f"{day} {format_time_12h(time)}"


class Reservations(commands.Cog):
    def __init__(self, bot: commands.Bot, backend: BackendClient, access_role_id: int, admin_role_id: int):
        self.bot = bot
        self.backend = backend
        self.access_role_id = access_role_id
        self.admin_role_id = admin_role_id

    # helpers

    def has_access(self, member) -> bool:
        get_role = getattr(member, "get_role", None)  # DMs give a User, which has no roles
        return get_role is not None and get_role(self.access_role_id) is not None

    def is_admin(self, member) -> bool:
        get_role = getattr(member, "get_role", None)
        return get_role is not None and get_role(self.admin_role_id) is not None

    async def display_name(self, discord_id) -> str:
        try:
            uid = int(discord_id)
        except (TypeError, ValueError):
            return "someone"
        user = self.bot.get_user(uid)
        if user is None:
            try:
                user = await self.bot.fetch_user(uid)
            except discord.HTTPException:
                return f"user {uid}"
        return getattr(user, "display_name", None) or getattr(user, "name", None) or f"user {uid}"

    async def describe_holder(self, holder: Optional[dict], viewer_id: int) -> str:
        if not holder:
            return "no one"
        kind = holder.get("type")
        if kind == "recording":
            return "a recording session"
        if kind == "closed":
            return "no one (the room is closed)"
        if holder.get("discordId") == str(viewer_id):
            return "you"
        return await self.display_name(holder.get("discordId"))

    async def send_backend_error(self, ctx, err: Exception) -> None:
        mention = ctx.author.mention
        if isinstance(err, BackendUnavailable):
            await ctx.send(f"{mention} the booking server isn't responding right now, try again in a bit "
                           f"(tell an officer if it keeps happening)")
            return
        assert isinstance(err, BackendError)
        if err.code == "SLOT_TAKEN":
            holder = err.details.get("holder") or {}
            when = _when(err.details.get("day", "?"), err.details.get("time", "00:00"))
            kind = holder.get("type")
            if kind == "recording":
                msg = f"that time is booked for a recording session ({when})"
            elif kind == "closed":
                msg = f"the room is closed at {when}"
            elif holder.get("discordId") == str(ctx.author.id):
                msg = f"you already have that room at {when}"
            else:
                msg = f"{when} is already reserved by {await self.display_name(holder.get('discordId'))}"
            await ctx.send(f"{mention} {msg}")
        elif err.code == "NOT_ENOUGH_HOURS":
            left = err.details.get("hoursLeft", 0)
            await ctx.send(f"{mention} you only have {format_hours(left)} hours left this week")
        elif err.code == "UNAUTHORIZED":
            log.error("backend rejected the bot's API key; check GTMN_API_KEY on both sides")
            await ctx.send(f"{mention} the bot can't log in to the booking server (API key mismatch), tell an officer")
        else:
            await ctx.send(f"{mention} {humanize_times(err.message)}")

    async def usage(self, ctx, command: str) -> None:
        await ctx.send(f"{ctx.author.mention} format for {PREFIX}{command} is {USAGE[command]}")

    # member commands

    @commands.command()
    async def ping(self, ctx):
        await ctx.send("pong")

    @commands.command()
    async def phelp(self, ctx):
        if not self.has_access(ctx.author):
            return
        if os.path.exists(LEGEND_FILE):
            await ctx.send(HELP_TEXT, file=discord.File(LEGEND_FILE, filename=LEGEND_FILE))
        else:
            await ctx.send(HELP_TEXT)

    @commands.command()
    async def reserve(self, ctx, room: str = None, day: str = None, start: str = None, duration: str = None):
        if not self.has_access(ctx.author):
            return
        if None in (room, day, start, duration):
            return await self.usage(ctx, "reserve")
        try:
            r, d, t, h = parse_room(room), parse_day(day), parse_time(start), parse_duration(duration)
        except ParseError as e:
            return await ctx.send(f"{ctx.author.mention} {e}")
        try:
            res = await self.backend.reserve(ctx.author.id, r, d, t, h)
        except (BackendError, BackendUnavailable) as e:
            return await self.send_backend_error(ctx, e)
        await ctx.send(
            f"{ctx.author.mention} reserved room {res['room']} on {res['day']} from "
            f"{format_time_12h(res['time'])} to {format_time_12h(res['endTime'])}. "
            f"You have {format_hours(res['hoursLeft'])} hours left this week.")

    @commands.command()
    async def cancel(self, ctx, room: str = None, day: str = None, start: str = None):
        if not self.has_access(ctx.author):
            return
        if room is not None and room.strip().lower() == "all":
            try:
                res = await self.backend.cancel_all(ctx.author.id)
            except (BackendError, BackendUnavailable) as e:
                return await self.send_backend_error(ctx, e)
            if not res.get("freed"):
                return await ctx.send(f"{ctx.author.mention} you don't have any upcoming reservations to cancel")
            return await ctx.send(f"{ctx.author.mention} cancelled all of your upcoming reservations. "
                                  f"You have {format_hours(res['hoursLeft'])} hours left this week.")
        if None in (room, day, start):
            return await self.usage(ctx, "cancel")
        try:
            r, d, t = parse_room(room), parse_day(day), parse_time(start)
        except ParseError as e:
            return await ctx.send(f"{ctx.author.mention} {e}")
        try:
            res = await self.backend.cancel(ctx.author.id, r, d, t)
        except (BackendError, BackendUnavailable) as e:
            return await self.send_backend_error(ctx, e)
        await ctx.send(f"{ctx.author.mention} cancelled room {r} from {_when(d, t)}. "
                       f"You have {format_hours(res['hoursLeft'])} hours left this week.")

    @commands.command()
    async def whohas(self, ctx, room: str = None, day: str = None, start: str = None):
        if not self.has_access(ctx.author):
            return
        if None in (room, day, start):
            return await self.usage(ctx, "whohas")
        try:
            r, d, t = parse_room(room), parse_day(day), parse_time(start)
        except ParseError as e:
            return await ctx.send(f"{ctx.author.mention} {e}")
        try:
            res = await self.backend.who_has(r, d, t)
        except (BackendError, BackendUnavailable) as e:
            return await self.send_backend_error(ctx, e)
        holder = res.get("holder")
        when = _when(res["day"], res["time"])
        if not holder:
            return await ctx.send(f"{ctx.author.mention} no one has room {r} reserved at {when}")
        who = await self.describe_holder(holder, ctx.author.id)
        if holder.get("type") == "closed":
            return await ctx.send(f"{ctx.author.mention} room {r} is closed at {when}")
        verb = "have" if who == "you" else "has"
        await ctx.send(f"{ctx.author.mention} {who} {verb} room {r} at {when}")

    @commands.command()
    async def hours(self, ctx):
        if not self.has_access(ctx.author):
            return
        try:
            res = await self.backend.hours(ctx.author.id)
        except (BackendError, BackendUnavailable) as e:
            return await self.send_backend_error(ctx, e)
        await ctx.send(f"{ctx.author.mention} you have {format_hours(res['hoursLeft'])} hours left to reserve this week")

    @commands.command()
    async def display(self, ctx):
        if not self.has_access(ctx.author):
            return
        try:
            schedule = await self.backend.schedule()
        except (BackendError, BackendUnavailable) as e:
            return await self.send_backend_error(ctx, e)
        png = render_schedule(schedule, ctx.author.id)
        await ctx.send(ctx.author.mention, file=discord.File(png, filename="schedule.png"))

    #  officer commands

    async def announce_displaced(self, ctx, displaced: list, reason: str) -> None:
        if not displaced:
            return
        lines = [f"<@{d['discordId']}> room {d['room']}, {_when(d['day'], d['time'])} "
                 f"({format_hours(d['duration'])} hours, refunded)" for d in displaced]
        await ctx.send(f"These reservations were removed for {reason}:\n" + "\n".join(lines))

    @commands.command()
    async def record(self, ctx, day: str = None, start: str = None, duration: str = None):
        if not self.is_admin(ctx.author):
            return
        if None in (day, start, duration):
            return await self.usage(ctx, "record")
        try:
            d, t, h = parse_day(day), parse_time(start), parse_duration(duration)
        except ParseError as e:
            return await ctx.send(f"{ctx.author.mention} {e}")
        try:
            res = await self.backend.record(d, t, h)
        except (BackendError, BackendUnavailable) as e:
            return await self.send_backend_error(ctx, e)
        await ctx.send(f"{ctx.author.mention} recording session booked (both rooms) on {_when(d, t)} "
                       f"for {format_hours(h)} hours")
        await self.announce_displaced(ctx, res.get("displaced", []), "a recording session")

    @commands.command()
    async def unrecord(self, ctx, day: str = None, start: str = None):
        if not self.is_admin(ctx.author):
            return
        if None in (day, start):
            return await self.usage(ctx, "unrecord")
        try:
            d, t = parse_day(day), parse_time(start)
        except ParseError as e:
            return await ctx.send(f"{ctx.author.mention} {e}")
        try:
            await self.backend.unrecord(d, t)
        except (BackendError, BackendUnavailable) as e:
            return await self.send_backend_error(ctx, e)
        await ctx.send(f"{ctx.author.mention} recording session at {_when(d, t)} cancelled")

    @commands.command()
    async def close(self, ctx, room: str = None, day: str = None, start: str = None, duration: str = None):
        if not self.is_admin(ctx.author):
            return
        if None in (room, day, start, duration):
            return await self.usage(ctx, "close")
        try:
            r, d, t, h = parse_room(room), parse_day(day), parse_time(start), parse_duration(duration)
        except ParseError as e:
            return await ctx.send(f"{ctx.author.mention} {e}")
        try:
            res = await self.backend.close_room(r, d, t, h)
        except (BackendError, BackendUnavailable) as e:
            return await self.send_backend_error(ctx, e)
        await ctx.send(f"{ctx.author.mention} room {r} closed on {_when(d, t)} for {format_hours(h)} hours")
        await self.announce_displaced(ctx, res.get("displaced", []), f"room {r} being closed")

    @commands.command()
    async def unclose(self, ctx, room: str = None, day: str = None, start: str = None):
        if not self.is_admin(ctx.author):
            return
        if None in (room, day, start):
            return await self.usage(ctx, "unclose")
        try:
            r, d, t = parse_room(room), parse_day(day), parse_time(start)
        except ParseError as e:
            return await ctx.send(f"{ctx.author.mention} {e}")
        try:
            await self.backend.unclose_room(r, d, t)
        except (BackendError, BackendUnavailable) as e:
            return await self.send_backend_error(ctx, e)
        await ctx.send(f"{ctx.author.mention} room {r} reopened from {_when(d, t)}")

    @commands.command()
    async def clear(self, ctx):
        if not self.is_admin(ctx.author):
            return
        await ctx.send("are you sure? this removes every reservation this week. type `yes` to confirm")

        def check(message):
            return message.author == ctx.author and message.channel == ctx.channel

        try:
            msg = await self.bot.wait_for("message", timeout=15.0, check=check)
        except asyncio.TimeoutError:
            return await ctx.send("clear command timed out")
        if msg.content.strip().lower() != "yes":
            return await ctx.send("clear cancelled")
        try:
            await self.backend.reset()
        except (BackendError, BackendUnavailable) as e:
            return await self.send_backend_error(ctx, e)
        await ctx.send("schedule cleared")

    @commands.command()
    async def give_access(self, ctx, member: discord.Member = None):
        if not self.is_admin(ctx.author):
            return
        if member is None:
            return await self.usage(ctx, "give_access")
        if self.has_access(member):
            return await ctx.send(f"{member.display_name} already has access")
        role = ctx.guild.get_role(self.access_role_id)
        await member.add_roles(role)
        await ctx.send(f"{member.display_name} now has practice room access")

    @commands.command()
    async def remove_access(self, ctx, member: discord.Member = None):
        if not self.is_admin(ctx.author):
            return
        if member is None:
            return await self.usage(ctx, "remove_access")
        role = member.get_role(self.access_role_id)
        if role is None:
            return await ctx.send(f"{member.display_name} doesn't have practice room access")
        await member.remove_roles(role)
        await ctx.send(f"{member.display_name} no longer has practice room access")

    async def cog_command_error(self, ctx, error):
        if isinstance(error, (commands.MemberNotFound, commands.BadArgument)):
            ctx.error_handled = True
            await ctx.send(f"{ctx.author.mention} I couldn't find that member, mention them like @name")
