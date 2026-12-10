import pytest

from parsing import (ParseError, format_hours, format_time_12h, humanize_times, parse_day,
                     parse_duration, parse_room, parse_time)


@pytest.mark.parametrize("text,expected", [("1", 1), ("2", 2), (" 2 ", 2), ("pr1", 1), ("PR2", 2), ("3", 3), ("0", 0)])
def test_parse_room(text, expected):
    assert parse_room(text) == expected


@pytest.mark.parametrize("text", ["", "   ", "one", "1.5", "-1", "pr", "room1", "1a", "²", "١", None])
def test_parse_room_rejects(text):
    with pytest.raises(ParseError):
        parse_room(text)


@pytest.mark.parametrize("text,expected", [
    ("monday", "monday"), ("Monday", "monday"), ("TUESDAY", "tuesday"), ("wed", "wednesday"),
    ("Thu", "thursday"), (" fri ", "friday"), ("sat", "saturday"), ("sunday", "sunday")])
def test_parse_day(text, expected):
    assert parse_day(text) == expected


@pytest.mark.parametrize("text", ["", "mon day", "mo", "tues", "funday", "1", "mondayy", None])
def test_parse_day_rejects(text):
    with pytest.raises(ParseError):
        parse_day(text)


@pytest.mark.parametrize("text,expected", [
    ("7pm", "19:00"), ("7:30pm", "19:30"), ("7:30PM", "19:30"), ("07:30pm", "19:30"),
    ("12am", "00:00"), ("12:30am", "00:30"), ("12pm", "12:00"), ("12:30pm", "12:30"),
    ("1am", "01:00"), ("11:30pm", "23:30"), ("19:30", "19:30"), ("0:00", "00:00"), ("9:00", "09:00"), ("7:30", "07:30"),
    ("7:15pm", "19:15"),
])
def test_parse_time(text, expected):
    assert parse_time(text) == expected


@pytest.mark.parametrize("text", [
    "", "7", "19", "7p", "pm", "13pm", "0am", "0pm", "7:60pm", "7:3pm", "7:300pm",
    "24:00", "25:30", "19:60", "7.30pm", "seven", "7:30 pm", "-1:00", None])
def test_parse_time_rejects(text):
    with pytest.raises(ParseError):
        parse_time(text)


@pytest.mark.parametrize("text,expected", [("1", 1.0), ("1.5", 1.5), (" 0.5 ", 0.5), ("3", 3.0), ("0", 0.0), ("-1", -1.0)])
def test_parse_duration(text, expected):
    assert parse_duration(text) == expected


@pytest.mark.parametrize("text", ["", "abc", "1,5", "nan", "inf", "-inf", "1h", None])
def test_parse_duration_rejects(text):
    with pytest.raises(ParseError):
        parse_duration(text)


@pytest.mark.parametrize("hhmm,expected", [
    ("00:00", "12am"), ("00:30", "12:30am"), ("09:00", "9am"), ("12:00", "12pm"),
    ("19:30", "7:30pm"), ("23:30", "11:30pm")])
def test_format_time_12h(hhmm, expected):
    assert format_time_12h(hhmm) == expected


def test_parse_and_format_round_trip_every_half_hour():
    for minutes in range(0, 24 * 60, 30):
        hhmm = f"{minutes // 60:02d}:{minutes % 60:02d}"
        assert parse_time(format_time_12h(hhmm)) == hhmm


def test_humanize_times_rewrites_backend_messages():
    assert humanize_times("tuesday 20:00 has already passed this week") == "tuesday 8pm has already passed this week"
    assert humanize_times("the weekly reset at monday 19:30") == "the weekly reset at monday 7:30pm"
    assert humanize_times("no times here") == "no times here"
    assert humanize_times("99:99 isn't a time") == "99:99 isn't a time"


def test_format_hours():
    assert format_hours(3.0) == "3"
    assert format_hours(2.5) == "2.5"
    assert format_hours(0) == "0"
