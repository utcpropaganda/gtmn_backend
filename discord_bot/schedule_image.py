
import io
from datetime import datetime, timedelta
from typing import Optional

from PIL import Image, ImageDraw, ImageFont

CELL_W = 40
CELL_H = 30
LEFT_PAD = 80
TOP_PAD = 40
COLS = 48
ROWS = 8
OFFSET = 39
SLOTS_PER_WEEK = 336
DAYS = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun", "Mon"]

COLOR_FREE = (240, 240, 240)
COLOR_MINE_1 = (100, 200, 150)
COLOR_MINE_2 = (106, 188, 226)
COLOR_RECORDING = (255, 28, 239)
COLOR_CLOSED = (237, 91, 21)
COLOR_BOTH = (255, 255, 150)
COLOR_ROOM_1 = (255, 180, 180)
COLOR_ROOM_2 = (180, 180, 255)


def _font() -> ImageFont.ImageFont:
    for name in ("arial.ttf", "DejaVuSans.ttf"):
        try:
            return ImageFont.truetype(name, 14)
        except OSError:
            continue
    return ImageFont.load_default()


def cell_style(pr1: Optional[dict], pr2: Optional[dict], viewer_id: int) -> tuple:
    """(label, color) for one half hour, given each room's holder (or None)."""
    me = str(viewer_id)

    def is_me(h):
        return bool(h) and h.get("type") == "user" and h.get("discordId") == me

    def is_type(h, t):
        return bool(h) and h.get("type") == t

    if is_me(pr1):
        return "X1", COLOR_MINE_1
    if is_me(pr2):
        return "X2", COLOR_MINE_2
    if is_type(pr1, "recording") or is_type(pr2, "recording"):
        return "R", COLOR_RECORDING
    if is_type(pr1, "closed") or is_type(pr2, "closed"):
        return "C", COLOR_CLOSED
    if pr1 and pr2:
        return "1&2", COLOR_BOTH
    if pr1:
        return "1", COLOR_ROOM_1
    if pr2:
        return "2", COLOR_ROOM_2
    return "", COLOR_FREE


def cell_origin(index: int) -> tuple:
    """Top-left pixel of the cell for a slot index (0 = Monday 7:30pm)."""
    raw = index + OFFSET
    return LEFT_PAD + (raw % COLS) * CELL_W, TOP_PAD + (raw // COLS) * CELL_H


def render_schedule(schedule: dict, viewer_id: int) -> io.BytesIO:
    rooms = schedule.get("rooms") or {}
    room1 = list(rooms.get("1") or [])
    room2 = list(rooms.get("2") or [])
    room1 += [None] * (SLOTS_PER_WEEK - len(room1))
    room2 += [None] * (SLOTS_PER_WEEK - len(room2))

    width = LEFT_PAD + COLS * CELL_W
    height = TOP_PAD + ROWS * CELL_H
    img = Image.new("RGB", (width, height), "white")
    draw = ImageDraw.Draw(img)
    font = _font()

    for index in range(SLOTS_PER_WEEK):
        x, y = cell_origin(index)
        label, color = cell_style(room1[index], room2[index], viewer_id)
        draw.rectangle([x, y, x + CELL_W, y + CELL_H], fill=color, outline="black")
        if label:
            draw.text((x + 10, y + 5), label, fill="black", font=font)

    for i, day in enumerate(DAYS):
        draw.text((10, TOP_PAD + i * CELL_H + 5), day, fill="black", font=font)
    start = datetime.strptime("00:00", "%H:%M")
    for i in range(0, COLS, 2):
        label = (start + timedelta(minutes=30 * i)).strftime("%I:%M")
        draw.text((LEFT_PAD + i * CELL_W, 5), label, fill="black", font=font)

    out = io.BytesIO()   # in memory: two people running >display at once can't clash
    img.save(out, format="PNG")
    out.seek(0)
    return out
