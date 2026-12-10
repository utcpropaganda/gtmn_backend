from PIL import Image

from schedule_image import (CELL_H, CELL_W, COLOR_BOTH, COLOR_CLOSED, COLOR_FREE, COLOR_MINE_1, COLOR_MINE_2,
                            COLOR_RECORDING, COLOR_ROOM_1, COLOR_ROOM_2, cell_origin, cell_style, render_schedule)

ME = 1489290466573947033


def user(uid):
    return {"type": "user", "discordId": str(uid)}


def pixel(img, index):
    x, y = cell_origin(index)
    return img.getpixel((x + CELL_W - 3, y + CELL_H - 3))   # inside the cell, away from the label


def test_cell_style_priorities():
    assert cell_style(None, None, ME) == ("", COLOR_FREE)
    assert cell_style(user(ME), None, ME) == ("X1", COLOR_MINE_1)
    assert cell_style(None, user(ME), ME) == ("X2", COLOR_MINE_2)
    assert cell_style(user(ME), {"type": "recording"}, ME)[0] == "X1"
    assert cell_style({"type": "recording"}, {"type": "recording"}, ME) == ("R", COLOR_RECORDING)
    assert cell_style({"type": "closed"}, None, ME) == ("C", COLOR_CLOSED)
    assert cell_style(None, {"type": "closed"}, ME) == ("C", COLOR_CLOSED)
    assert cell_style(user(1), user(2), ME) == ("1&2", COLOR_BOTH)
    assert cell_style(user(1), None, ME) == ("1", COLOR_ROOM_1)
    assert cell_style(None, user(2), ME) == ("2", COLOR_ROOM_2)


def test_all_colors_are_valid_rgb():
    for color in (COLOR_FREE, COLOR_MINE_1, COLOR_MINE_2, COLOR_RECORDING, COLOR_CLOSED, COLOR_BOTH,
                  COLOR_ROOM_1, COLOR_ROOM_2):
        assert all(0 <= c <= 255 for c in color), color


def test_cell_positions_match_the_old_layout():
    # index 0 = monday 7:30pm: first row, column 39
    assert cell_origin(0) == (80 + 39 * CELL_W, 40)
    # index 9 = tuesday 12am: second row, column 0
    assert cell_origin(9) == (80, 40 + CELL_H)
    # index 335 = next monday 7pm: last row, column 38
    assert cell_origin(335) == (80 + 38 * CELL_W, 40 + 7 * CELL_H)


def test_render_colors_the_right_cells():
    room1 = [None] * 336
    room2 = [None] * 336
    room1[0] = user(ME)
    room2[1] = user(ME)
    room1[2] = {"type": "recording"}
    room2[2] = {"type": "recording"}
    room2[3] = {"type": "closed"}
    room1[4], room2[4] = user(1), user(2)
    room1[5] = user(1)
    room2[335] = user(2)
    img = Image.open(render_schedule({"rooms": {"1": room1, "2": room2}}, ME))
    assert img.format == "PNG"
    assert img.size == (80 + 48 * CELL_W, 40 + 8 * CELL_H)
    assert pixel(img, 0) == COLOR_MINE_1
    assert pixel(img, 1) == COLOR_MINE_2
    assert pixel(img, 2) == COLOR_RECORDING
    assert pixel(img, 3) == COLOR_CLOSED
    assert pixel(img, 4) == COLOR_BOTH
    assert pixel(img, 5) == COLOR_ROOM_1
    assert pixel(img, 6) == COLOR_FREE
    assert pixel(img, 335) == COLOR_ROOM_2


def test_render_is_per_viewer():
    room1 = [None] * 336
    room1[10] = user(ME)
    schedule = {"rooms": {"1": room1, "2": [None] * 336}}
    assert pixel(Image.open(render_schedule(schedule, ME)), 10) == COLOR_MINE_1
    assert pixel(Image.open(render_schedule(schedule, 12345)), 10) == COLOR_ROOM_1


def test_render_tolerates_short_or_missing_data():
    Image.open(render_schedule({}, ME))
    Image.open(render_schedule({"rooms": {"1": [user(1)]}}, ME))
    Image.open(render_schedule({"rooms": {"1": [{"type": "something-new"}] * 336, "2": None}}, ME))
