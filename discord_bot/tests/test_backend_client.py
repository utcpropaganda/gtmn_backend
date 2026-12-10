"""BackendClient against a fake HTTP server: request shapes, headers, and error handling."""
import asyncio
import json

import pytest
from aiohttp import web
from aiohttp.test_utils import TestServer

from backend import BackendClient, BackendError, BackendUnavailable

KEY = "secret-key"


class FakeBackend:

    def __init__(self):
        self.requests = []
        self.reply = (200, {"ok": True})
        self.delay = 0.0

    async def handle(self, request: web.Request):
        body = await request.text()
        self.requests.append({
            "method": request.method,
            "path": request.path,
            "query": dict(request.query),
            "headers": dict(request.headers),
            "json": json.loads(body) if body else None,
        })
        if self.delay:
            await asyncio.sleep(self.delay)
        status, payload = self.reply
        if isinstance(payload, str):
            return web.Response(status=status, text=payload, content_type="text/html")
        return web.json_response(payload, status=status)


@pytest.fixture
async def server():
    fake = FakeBackend()
    app = web.Application()
    app.router.add_route("*", "/{tail:.*}", fake.handle)
    srv = TestServer(app)
    await srv.start_server()
    srv.fake = fake
    yield srv
    await srv.close()


@pytest.fixture
async def client(server):
    c = BackendClient(str(server.make_url("")), KEY, timeout=2)
    await c.start()
    yield c
    await c.close()


async def test_every_request_sends_the_api_key(server, client):
    await client.schedule()
    await client.hours(1)
    await client.reset()
    for req in server.fake.requests:
        assert req["headers"]["X-Api-Key"] == KEY


async def test_reserve_sends_discord_id_as_a_string(server, client):
    server.fake.reply = (201, {"room": 1, "hoursLeft": 2.0})
    res = await client.reserve(1489290466573947033, 1, "tuesday", "20:00", 1.5)
    assert res == {"room": 1, "hoursLeft": 2.0}
    req = server.fake.requests[0]
    assert (req["method"], req["path"]) == ("POST", "/api/reservations")
    assert req["json"] == {"discordId": "1489290466573947033", "room": 1, "day": "tuesday",
                           "time": "20:00", "duration": 1.5}
    assert req["headers"]["Content-Type"].startswith("application/json")


@pytest.mark.parametrize("call,method,path,body", [
    (lambda c: c.cancel(5, 2, "friday", "10:30"), "POST", "/api/reservations/cancel",
     {"discordId": "5", "room": 2, "day": "friday", "time": "10:30"}),
    (lambda c: c.cancel_all(5), "POST", "/api/reservations/cancel-all", {"discordId": "5"}),
    (lambda c: c.hours(1489290466573947033), "GET", "/api/users/1489290466573947033/hours", None),
    (lambda c: c.schedule(), "GET", "/api/schedule", None),
    (lambda c: c.record("saturday", "14:00", 2), "POST", "/api/admin/record",
     {"day": "saturday", "time": "14:00", "duration": 2}),
    (lambda c: c.unrecord("saturday", "14:00"), "POST", "/api/admin/unrecord", {"day": "saturday", "time": "14:00"}),
    (lambda c: c.close_room(1, "sunday", "10:00", 4), "POST", "/api/admin/close",
     {"room": 1, "day": "sunday", "time": "10:00", "duration": 4}),
    (lambda c: c.unclose_room(1, "sunday", "10:00"), "POST", "/api/admin/unclose",
     {"room": 1, "day": "sunday", "time": "10:00"}),
    (lambda c: c.reset(), "POST", "/api/admin/reset", None),
])
async def test_endpoints_and_bodies(server, client, call, method, path, body):
    await call(client)
    req = server.fake.requests[0]
    assert (req["method"], req["path"], req["json"]) == (method, path, body)


async def test_whohas_sends_query_parameters(server, client):
    await client.who_has(2, "tuesday", "20:00")
    req = server.fake.requests[0]
    assert (req["method"], req["path"]) == ("GET", "/api/whohas")
    assert req["query"] == {"room": "2", "day": "tuesday", "time": "20:00"}


async def test_4xx_json_errors_become_backend_errors(server, client):
    server.fake.reply = (409, {"error": "SLOT_TAKEN", "message": "room 1 is already reserved",
                               "details": {"holder": {"type": "user", "discordId": "7"}, "time": "20:00"}})
    with pytest.raises(BackendError) as info:
        await client.reserve(5, 1, "tuesday", "20:00", 1)
    err = info.value
    assert (err.status, err.code, err.message) == (409, "SLOT_TAKEN", "room 1 is already reserved")
    assert err.details["holder"]["discordId"] == "7"


async def test_error_without_details_gets_empty_details(server, client):
    server.fake.reply = (400, {"error": "INVALID_DAY", "message": "bad day"})
    with pytest.raises(BackendError) as info:
        await client.reserve(5, 1, "x", "20:00", 1)
    assert info.value.details == {}


async def test_401_is_a_backend_error(server, client):
    server.fake.reply = (401, {"error": "UNAUTHORIZED", "message": "missing or wrong X-Api-Key header"})
    with pytest.raises(BackendError) as info:
        await client.schedule()
    assert info.value.code == "UNAUTHORIZED"


async def test_non_json_4xx_still_raises_backend_error(server, client):
    server.fake.reply = (404, "<html>not found</html>")
    with pytest.raises(BackendError) as info:
        await client.schedule()
    assert info.value.code == "HTTP_404"


@pytest.mark.parametrize("reply", [
    (500, {"error": "INTERNAL", "message": "something went wrong on the server"}),
    (502, "<html>bad gateway</html>"),
    (503, "unavailable"),
])
async def test_5xx_means_unavailable(server, client, reply):
    server.fake.reply = reply
    with pytest.raises(BackendUnavailable):
        await client.schedule()


async def test_timeout_means_unavailable(server):
    server.fake.delay = 1.0
    async with BackendClient(str(server.make_url("")), KEY, timeout=0.2) as c:
        with pytest.raises(BackendUnavailable):
            await c.schedule()


async def test_connection_refused_means_unavailable():
    async with BackendClient("http://127.0.0.1:9", KEY, timeout=2) as c: # shouldnt respond
        with pytest.raises(BackendUnavailable):
            await c.hours(1)


async def test_client_starts_its_session_lazily(server):
    c = BackendClient(str(server.make_url("")), KEY)
    try:
        await c.schedule()    # no start() call
        assert len(server.fake.requests) == 1
    finally:
        await c.close()


def test_api_key_is_required():
    with pytest.raises(ValueError):
        BackendClient("http://localhost:8080", "")


async def test_trailing_slash_in_base_url(server):
    async with BackendClient(str(server.make_url("")) + "/", KEY) as c:
        await c.schedule()
    assert server.fake.requests[0]["path"] == "/api/schedule"


async def test_many_concurrent_requests_share_one_client(server, client):
    await asyncio.gather(*(client.hours(i + 1) for i in range(50)))
    assert len(server.fake.requests) == 50
    assert {r["path"] for r in server.fake.requests} == {f"/api/users/{i + 1}/hours" for i in range(50)}
