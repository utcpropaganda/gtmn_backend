"""Generate a one-time SQL import for a fresh GTMN schema. Output contains Discord IDs."""
import argparse
from datetime import datetime
from pathlib import Path

KINDS = {"U": "USER", "R": "RECORDING", "C": "CLOSED"}


def convert(lines):
    if len(lines) < 2 or lines[0] != "gtmn-state v1" or not lines[1].startswith("week "):
        raise ValueError("Expected a GTMN v1 calendar")
    week = datetime.strptime(lines[1][5:], "%Y-%m-%dT%H:%M")
    if week.weekday() != 0 or (week.hour, week.minute) != (19, 30):
        raise ValueError("Unexpected week start")
    sql = ["""begin;
do $$
begin
    update gtmn.calendar set week_start = '%s', revision = 1
    where id = 1 and revision = 0 and week_start is null;
    if not found or exists (select from gtmn.slots) then
        raise exception 'Calendar already initialized';
    end if;
end $$;""" % week.isoformat()]
    for line in lines[2:]:
        tag, room, index, kind, *ids = line.split()
        if tag != "slot" or kind not in KINDS or len(ids) != int(kind == "U"):
            raise ValueError("Invalid slot")
        user = int(ids[0]) if ids else "NULL"
        sql.append("insert into gtmn.slots (room, slot_index, kind, discord_id) "
                   f"values ({int(room)}, {int(index)}, '{KINDS[kind]}', {user});")
    return "\n".join(sql + ["commit;"])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("calendar", type=Path)
    args = parser.parse_args()
    print(convert(args.calendar.read_text(encoding="utf-8").splitlines()))
