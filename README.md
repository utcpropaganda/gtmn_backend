# GTMN scheduler

## Raspberry Pi deployment

Use a 64-bit Raspberry Pi OS (arm64), Docker Engine and Compose v2.
Run commands from the directory containing compose.yaml. The Python bot talks to a single
Spring Boot scheduler on the private Compose network. Neither service publishes a host port.
The scheduler connects to Supabase PostgreSQL over TLS. Keep one scheduler and one bot running.
The current calendar is cached in memory. Every change replaces the occupied slots in a transaction
with a revision check. A restart loads only the current New York booking week. Old rows are
replaced on the next save. There is no permanent member directory or booking history.

### Set up Supabase once

1. Create a Supabase project and save its admin database password in a password manager.
2. In SQL Editor run [supabase/schema.sql](supabase/schema.sql) once on a fresh project.
   Keep the gtmn schema private. The gtmn_bot role only has access to the operations needed
   on the two calendar tables. Leave the schema out of the Data API exposed schemas.
3. Set the role password. From a trusted machine with psql, use the **Session pooler**
   details in [Connect](https://supabase.com/docs/guides/database/connecting-to-postgres).
   Replace HOST and REF using the displayed values. Enter the project password at the prompt.
   Run the last two lines inside psql. Choose a new random password for gtmn_bot.
   This avoids typing a cleartext password in saved SQL or shell history.

   ```sh
   psql "host=HOST port=5432 dbname=postgres user=postgres.REF sslmode=require" -W
   \password gtmn_bot
   \q
   ```

4. Optional migration before first startup. Stop the old scheduler and bot, back up
   calendar_state.txt and run the following with Python 3.9+ on a trusted machine.
   Only import a current-week calendar. The script refuses to overwrite an initialized
   calendar. The generated SQL contains private Discord IDs. Keep it local.

   ```sh
   umask 077
   python3 supabase/import_calendar.py /path/to/calendar_state.txt > import.sql
   psql "host=HOST port=5432 dbname=postgres user=postgres.REF sslmode=require" -W -v ON_ERROR_STOP=1 -f import.sql
   ```

### Configure the Pi

```sh
umask 077
cp -n .env.example .env
chmod 600 .env
openssl rand -hex 32
nano .env
```

- Set GTMN_API_KEY to the freshly generated string. Retire the former hardcoded key anywhere it was used.
- Supply DISCORD_TOKEN and any existing role overrides. Blank role fields keep the club defaults.
  Keep the existing bot permissions and message content intent.
- In GTMN_DB_URL replace only POOLER_HOST with the session pooler hostname.
  Keep the JDBC prefix, port 5432 and certificate verification settings.
  Compose mounts the [public Supabase CA](https://supabase-downloads.s3-ap-southeast-1.amazonaws.com/prod/ssl/prod-ca-2021.crt)
  read-only at /app/supabase-ca.crt. For an older .env replace
  `sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory` with `sslrootcert=/app/supabase-ca.crt`.
  Outside Docker use the absolute local path to supabase/prod-ca-2021.crt instead.
- Set GTMN_DB_USER to gtmn_bot.REF using your project reference and GTMN_DB_PASSWORD to the
  role password. Single-quote values containing dollar signs or spaces. No Supabase API key is needed.
- Protect access to the Pi and Docker. Container inspection and expanded Compose output can reveal secrets.

```sh
docker compose config --quiet
docker compose up -d --build --wait
docker compose ps
docker compose logs --tail=50 scheduler bot
```

Verify a test reservation in Discord, run `docker compose restart scheduler`, wait for healthy
status and check the schedule again. Cancel the test booking. If startup fails, check the
pooler host, role suffix, password, schema and outbound TCP 5432. Keep TLS verification enabled.
Both services restart automatically when Docker starts unless manually stopped.
After changing .env run `docker compose up -d --wait` to recreate affected containers.

### Running without Docker

Export GTMN_API_KEY and the three GTMN_DB_* variables in the scheduler shell and run
`./mvnw spring-boot:run` in gtmn_scheduler with Java 17+. In discord_bot install requirements.txt,
configure its local .env with the same API key, Discord token and numeric role IDs, and run
`python bot.py`. The bot defaults to localhost port 8080.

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
# Use a separate, disposable database with the schema installed and GTMN_DB_* exported. THIS RESETS THE CALENDAR.
cd gtmn_scheduler && GTMN_API_KEY=dev-key ./mvnw spring-boot:run
cd discord_bot && GTMN_LIVE_BACKEND_URL=http://localhost:8080 GTMN_API_KEY=dev-key pytest -m live -v
```
