"""

    async client for the GTMN scheduler springboot backend

raises:
- BackendError: {"error": CODE, "message": ...}
- BackendUnavailable: 5xx
"""
import asyncio
import logging
from typing import Any, Optional

import aiohttp

log = logging.getLogger(__name__)

API_KEY_HEADER = "X-Api-Key"


class BackendError(Exception):
    def __init__(self, status: int, code: str, message: str, details: Optional[dict] = None):
        super().__init__(f"{status} {code}: {message}")
        self.status = status
        self.code = code
        self.message = message
        self.details = details or {}


class BackendUnavailable(Exception):
    """Network error, timeout, or the server failed (5xx)."""


class BackendClient:
    def __init__(self, base_url: str, api_key: str, timeout: float = 10.0,
                 session: Optional[aiohttp.ClientSession] = None):
        if not api_key:
            raise ValueError("an API key is required (GTMN_API_KEY)")
        self.base_url = base_url.rstrip("/")
        self._api_key = api_key
        self._timeout = aiohttp.ClientTimeout(total=timeout)
        self._session = session
        self._owns_session = session is None

    async def start(self) -> None:
        if self._session is None:
            self._session = aiohttp.ClientSession(timeout=self._timeout)

    async def close(self) -> None:
        if self._session is not None and self._owns_session:
            await self._session.close()
        self._session = None

    async def __aenter__(self) -> "BackendClient":
        await self.start()
        return self

    async def __aexit__(self, *exc) -> None:
        await self.close()

    # NOTE: members

    async def reserve(self, discord_id: int, room: int, day: str, time: str, duration: float) -> dict:
        return await self._request("POST", "/api/reservations", json={
            "discordId": str(discord_id), "room": room, "day": day, "time": time, "duration": duration})

    async def cancel(self, discord_id: int, room: int, day: str, time: str) -> dict:
        return await self._request("POST", "/api/reservations/cancel", json={
            "discordId": str(discord_id), "room": room, "day": day, "time": time})

    async def cancel_all(self, discord_id: int) -> dict:
        return await self._request("POST", "/api/reservations/cancel-all", json={"discordId": str(discord_id)})

    async def who_has(self, room: int, day: str, time: str) -> dict:
        return await self._request("GET", "/api/whohas", params={"room": str(room), "day": day, "time": time})

    async def hours(self, discord_id: int) -> dict:
        return await self._request("GET", f"/api/users/{int(discord_id)}/hours")

    async def schedule(self) -> dict:
        return await self._request("GET", "/api/schedule")

    # NOTE: officers

    async def record(self, day: str, time: str, duration: float) -> dict:
        return await self._request("POST", "/api/admin/record", json={"day": day, "time": time, "duration": duration})

    async def unrecord(self, day: str, time: str) -> dict:
        return await self._request("POST", "/api/admin/unrecord", json={"day": day, "time": time})

    async def close_room(self, room: int, day: str, time: str, duration: float) -> dict:
        return await self._request("POST", "/api/admin/close", json={
            "room": room, "day": day, "time": time, "duration": duration})

    async def unclose_room(self, room: int, day: str, time: str) -> dict:
        return await self._request("POST", "/api/admin/unclose", json={"room": room, "day": day, "time": time})

    async def reset(self) -> dict:
        return await self._request("POST", "/api/admin/reset")

    # private

    async def _request(self, method: str, path: str, *, json: Any = None, params: Optional[dict] = None) -> dict:
        if self._session is None:
            await self.start()
        url = self.base_url + path
        headers = {API_KEY_HEADER: self._api_key}
        try:
            async with self._session.request(method, url, json=json, params=params, headers=headers,
                                             timeout=self._timeout) as resp:
                text = await resp.text()
                data = None
                if resp.content_type == "application/json" and text:
                    try:
                        data = await resp.json(content_type=None)
                    except ValueError:
                        data = None
                if resp.status < 400:
                    return data if isinstance(data, dict) else {}
                if isinstance(data, dict) and "error" in data:
                    if resp.status >= 500:
                        log.error("backend error on %s %s: %s", method, path, data)
                        raise BackendUnavailable(f"backend failed: {data.get('message')}")
                    raise BackendError(resp.status, str(data["error"]), str(data.get("message", "")),
                                       data.get("details") if isinstance(data.get("details"), dict) else {})
                if resp.status >= 500:
                    raise BackendUnavailable(f"backend returned HTTP {resp.status}")
                raise BackendError(resp.status, f"HTTP_{resp.status}", text[:200] or f"HTTP {resp.status}")
        except (aiohttp.ClientError, asyncio.TimeoutError) as e:
            log.warning("backend unreachable on %s %s: %r", method, path, e)
            raise BackendUnavailable(str(e) or type(e).__name__) from e
