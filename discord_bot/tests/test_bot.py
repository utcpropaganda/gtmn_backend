"""Bot wiring: startup registers every command, shutdown closes the backend client,
and the global error handler (autocorrect) behaves."""
from unittest.mock import AsyncMock, MagicMock

import pytest
from discord.ext import commands

import bot as bot_module
from conftest import FakeCtx, FakeMember, make_backend
from reservations_cog import USAGE

EXPECTED_COMMANDS = {"ping", "phelp", "reserve", "cancel", "whohas", "hours", "display", "record",
                     "unrecord", "close", "unclose", "clear", "give_access", "remove_access"}


@pytest.fixture
async def gtmn_bot():
    backend = make_backend()
    b = bot_module.GTMNBot(backend, access_role_id=111, admin_role_id=222)
    await b.setup_hook()
    yield b


async def test_setup_registers_every_command_and_starts_the_client(gtmn_bot):
    gtmn_bot.backend.start.assert_awaited_once()
    names = {c.name for c in gtmn_bot.commands}
    assert EXPECTED_COMMANDS <= names
    assert gtmn_bot.command_prefix == ">"
    assert gtmn_bot.intents.message_content


def test_every_command_with_arguments_has_a_usage_line():
    assert set(USAGE) == {"reserve", "cancel", "whohas", "record", "unrecord", "close", "unclose",
                          "give_access", "remove_access"}


async def test_close_closes_the_backend_client(gtmn_bot):
    await gtmn_bot.close()
    gtmn_bot.backend.close.assert_awaited_once()


def error_ctx(content, invoked_with):
    ctx = FakeCtx(FakeMember(1, "x"))
    ctx.prefix = ">"
    ctx.invoked_with = invoked_with
    ctx.message = MagicMock(content=content)
    ctx.command = None
    return ctx


async def test_typos_are_autocorrected_and_rerun(gtmn_bot):
    gtmn_bot.process_commands = AsyncMock()
    ctx = error_ctx(">reserv 1 tuesday 8pm 1", "reserv")
    await gtmn_bot.on_command_error(ctx, commands.CommandNotFound())
    assert "autocorrected to `reserve`" in ctx.text
    assert ctx.message.content == ">reserve 1 tuesday 8pm 1"
    gtmn_bot.process_commands.assert_awaited_once_with(ctx.message)


async def test_nonsense_commands_point_to_phelp(gtmn_bot):
    gtmn_bot.process_commands = AsyncMock()
    ctx = error_ctx(">zzzzzz", "zzzzzz")
    await gtmn_bot.on_command_error(ctx, commands.CommandNotFound())
    assert ">phelp" in ctx.text
    gtmn_bot.process_commands.assert_not_called()


async def test_errors_a_cog_already_handled_are_not_repeated(gtmn_bot):
    ctx = error_ctx(">give_access nobody", "give_access")
    ctx.error_handled = True
    await gtmn_bot.on_command_error(ctx, commands.BadArgument())
    assert ctx.sent == []


async def test_unexpected_errors_get_a_generic_reply(gtmn_bot):
    ctx = error_ctx(">hours", "hours")
    await gtmn_bot.on_command_error(ctx, commands.CommandInvokeError(RuntimeError("boom")))
    assert "something went wrong" in ctx.text


def test_main_refuses_to_start_without_settings(monkeypatch):
    monkeypatch.delenv("DISCORD_TOKEN", raising=False)
    monkeypatch.delenv("GTMN_API_KEY", raising=False)
    monkeypatch.setattr("dotenv.load_dotenv", lambda *a, **k: None)
    with pytest.raises(SystemExit):
        bot_module.main()
