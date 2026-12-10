"""Shared test helpers: fake Discord objects and a fake backend."""
import os
import sys
from unittest.mock import AsyncMock, MagicMock

import pytest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

from backend import BackendClient
from reservations_cog import Reservations

ACCESS_ROLE = 111
ADMIN_ROLE = 222
ALICE_ID = 1489290466573947033
BOB_ID = 222222222222222222


class FakeMember:
    def __init__(self, uid, name, roles=()):
        self.id = uid
        self.name = name
        self.display_name = name
        self.mention = f"<@{uid}>"
        self.roles = set(roles)
        self.add_roles = AsyncMock(side_effect=lambda role: self.roles.add(role.id))
        self.remove_roles = AsyncMock(side_effect=lambda role: self.roles.discard(role.id))

    def get_role(self, role_id):
        return MagicMock(id=role_id) if role_id in self.roles else None


class FakeGuild:
    def get_role(self, role_id):
        return MagicMock(id=role_id)


class FakeCtx:
    def __init__(self, author):
        self.author = author
        self.channel = object()
        self.guild = FakeGuild()
        self.sent = []

    async def send(self, content=None, **kwargs):
        self.sent.append((content, kwargs))

    @property
    def text(self):
        return "\n".join(str(c) for c, _ in self.sent)


def make_backend():
    backend = MagicMock(spec=BackendClient)
    for name in ("reserve", "cancel", "cancel_all", "who_has", "hours", "schedule", "record",
                 "unrecord", "close_room", "unclose_room", "reset", "start", "close"):
        setattr(backend, name, AsyncMock(name=name))
    return backend


@pytest.fixture
def backend():
    return make_backend()


@pytest.fixture
def bot():
    b = MagicMock()
    users = {BOB_ID: MagicMock(display_name="bob")}
    b.get_user = MagicMock(side_effect=lambda uid: users.get(uid))
    b.fetch_user = AsyncMock(return_value=MagicMock(display_name="fetched-user"))
    b.wait_for = AsyncMock()
    return b


@pytest.fixture
def cog(bot, backend):
    return Reservations(bot, backend, ACCESS_ROLE, ADMIN_ROLE)


@pytest.fixture
def alice():
    return FakeMember(ALICE_ID, "alice", roles=[ACCESS_ROLE])


@pytest.fixture
def officer():
    return FakeMember(999, "officer", roles=[ACCESS_ROLE, ADMIN_ROLE])


@pytest.fixture
def outsider():
    return FakeMember(555, "outsider", roles=[])


async def run(cog, command_name, ctx, *args):
    command = getattr(cog, command_name)
    await command.callback(cog, ctx, *args)
    return ctx
