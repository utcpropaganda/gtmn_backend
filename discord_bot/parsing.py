"""
    parsing discord messages 
"""
import math
import re

DAYS = ("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")

_TIME_12H = re.compile(r"^(\d{1,2})(?::(\d{2}))?([ap]m)$")
_TIME_24H = re.compile(r"^(\d{1,2}):(\d{2})$")
_HHMM = re.compile(r"\b(\d{2}):(\d{2})\b")


class ParseError(ValueError):
    """message format isn't understandable, message should be shown to user"""


def parse_room(text: str) -> int:
    t = (text or "").strip().lower()
    if t.startswith("pr"):
        t = t[2:]
    if not t.isascii() or not t.isdigit():
        raise ParseError("<roomNumber> must be 1 or 2 (pr1 or pr2)")
    return int(t)


def parse_day(text: str) -> str:
    t = (text or "").strip().lower()
    for day in DAYS:
        if t == day or t == day[:3]:
            return day
    raise ParseError("<day> must be a day name (monday to sunday, or mon to sun), it isn't case sensitive")


def parse_time(text: str) -> str:
    """'7pm', '7:30pm', '12am', or 24-hour '19:30' -> '19:30'
    """
    t = (text or "").strip().lower()
    m = _TIME_12H.match(t)
    if m:
        hour, minute = int(m.group(1)), int(m.group(2) or 0)
        if not 1 <= hour <= 12 or minute > 59:
            raise ParseError(f"'{text}' isn't a real time")
        hour = hour % 12 + (12 if m.group(3) == "pm" else 0)
        return f"{hour:02d}:{minute:02d}"
    m = _TIME_24H.match(t)
    if m:
        hour, minute = int(m.group(1)), int(m.group(2))
        if hour > 23 or minute > 59:
            raise ParseError(f"'{text}' isn't a real time")
        return f"{hour:02d}:{minute:02d}"
    raise ParseError("<startTime> must look like 7pm or 7:30pm (or 24-hour 19:30)")


def parse_duration(text: str) -> float:
    try:
        value = float((text or "").strip())
    except ValueError:
        raise ParseError("<duration> must be a number of hours, like 1 or 1.5") from None
    if math.isnan(value) or math.isinf(value):
        raise ParseError("<duration> must be a number of hours, like 1 or 1.5")
    return value


def format_time_12h(hhmm: str) -> str:
    """'19:30' -> '7:30pm', '00:00' -> '12am'."""
    hour, minute = (int(x) for x in hhmm.split(":"))
    suffix = "am" if hour < 12 else "pm"
    h12 = hour % 12 or 12
    return f"{h12}{suffix}" if minute == 0 else f"{h12}:{minute:02d}{suffix}"


def humanize_times(message: str) -> str:
    """converts any 24-hour 'HH:MM' in a backend message as 12-hour time."""
    def repl(m: re.Match) -> str:
        hour, minute = int(m.group(1)), int(m.group(2))
        if hour > 23 or minute > 59:
            return m.group(0)
        return format_time_12h(m.group(0))
    return _HHMM.sub(repl, message)


def format_hours(hours: float) -> str:
    """3.0 -> '3', 2.5 -> '2.5'."""
    return str(int(hours)) if float(hours).is_integer() else str(hours)
