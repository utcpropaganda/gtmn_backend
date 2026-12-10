# gtmn_backend

- `gtmn_scheduler/`
- `discord_bot/`

## how to run

.env file must be filled
```bash
# backend
cd gtmn_scheduler
./mvnw spring-boot:run            # serves http://localhost:8080

# bot
cd discord_bot
pip install -r requirements.txt
cp .env.example .env              # fill in DISCORD_TOKEN and the same GTMN_API_KEY
python bot.py
```

Backend settings (environment variables):

| Variable | Default | Meaning |
|---|---|---|
| `GTMN_API_KEY` | none (required) | shared secret the bot sends in `X-Api-Key` |
| `GTMN_STATE_FILE` | `calendar_state.txt` | where bookings are saved; empty = memory only |

## API

Every endpoint except `/api/healthcheck` needs the header `X-Api-Key`. Days are `monday`..`sunday`, times are 24-hour `HH:mm` on :00 or :30, durations are hours, and Discord IDs are strings.

| Method | Path | Body / query |
|---|---|---|
| GET | `/api/healthcheck` | |
| POST | `/api/reservations` | `{discordId, room, day, time, duration}` → 201 |
| POST | `/api/reservations/cancel` | `{discordId, room, day, time}` |
| POST | `/api/reservations/cancel-all` | `{discordId}` |
| GET | `/api/whohas` | `?room=&day=&time=` |
| GET | `/api/users/{discordId}/hours` | |
| GET | `/api/schedule` | the whole week: `rooms."1"` / `rooms."2"`, 336 slots each, index 0 = monday 19:30 |
| POST | `/api/admin/record` | `{day, time, duration}` (both rooms) |
| POST | `/api/admin/unrecord` | `{day, time}` |
| POST | `/api/admin/close` | `{room, day, time, duration}` |
| POST | `/api/admin/unclose` | `{room, day, time}` |
| POST | `/api/admin/reset` | |

Errors look like `{"error": "SLOT_TAKEN", "message": "...", "details": {...}}`:

| Status | Codes |
|---|---|
| 400 | `BAD_REQUEST`, `INVALID_DISCORD_ID`, `INVALID_ROOM`, `INVALID_DAY`, `INVALID_TIME`, `INVALID_DURATION`, `OUT_OF_WEEK`, `SLOT_IN_PAST` |
| 401 | `UNAUTHORIZED` |
| 404 | `NO_BOOKING`, `NO_BLOCK` |
| 409 | `SLOT_TAKEN` (details: `holder`, `day`, `time`), `NOT_ENOUGH_HOURS` (details: `hoursLeft`) |

## Tests

```bash
# tests for backend: rules, concurrency, saving/loading, and HTTP tests
cd gtmn_scheduler
./mvnw test

# tests for bot: parsing, the HTTP client, every command, the schedule image
cd discord_bot
pip install -r requirements-dev.txt
pytest

# end-to-end: the bot's client and commands against a running backend
# Warning :3 THIS RESETS THE CALENDAR
cd gtmn_scheduler && GTMN_API_KEY=dev-key GTMN_STATE_FILE= ./mvnw spring-boot:run
cd discord_bot && GTMN_LIVE_BACKEND_URL=http://localhost:8080 GTMN_API_KEY=dev-key pytest -m live -v
```

GitHub Actions (`.github/workflows/tests.yml`) runs all three on every push.
