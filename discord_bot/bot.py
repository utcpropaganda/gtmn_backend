"""

env file stuff
  DISCORD_TOKEN       the bot token
  GTMN_BACKEND_URL    where the Spring Boot backend runs, default http://localhost:8080
  GTMN_API_KEY        shared secret; must match the backend's GTMN_API_KEY
  PR_ACCESS_ROLE_ID   optional, defaults to the club server's role
  ADMIN_ROLE_ID       optional, defaults to the club server's role
"""
import difflib
import logging
import os

import discord
from discord.ext import commands

from backend import BackendClient
from reservations_cog import PREFIX, Reservations

log = logging.getLogger(__name__)

DEFAULT_PR_ACCESS_ROLE_ID = 1489290466573947033
DEFAULT_ADMIN_ROLE_ID = 1489297257785463035


class GTMNBot(commands.Bot):
    def __init__(self, backend: BackendClient, access_role_id: int, admin_role_id: int):
        intents = discord.Intents.default()
        intents.message_content = True  # needed for prefix commands
        super().__init__(command_prefix=PREFIX, intents=intents)
        self.backend = backend
        self.access_role_id = access_role_id
        self.admin_role_id = admin_role_id

    async def setup_hook(self) -> None:
        await self.backend.start()
        await self.add_cog(Reservations(self, self.backend, self.access_role_id, self.admin_role_id))

    async def close(self) -> None:
        await self.backend.close()
        await super().close()

    async def on_command_error(self, ctx, error):
        if getattr(ctx, "error_handled", False):
            return
        if isinstance(error, commands.CommandNotFound):
            names = [cmd.name for cmd in self.commands]
            closest = difflib.get_close_matches(ctx.invoked_with or "", names, n=1)
            if closest:
                rest = ctx.message.content[len((ctx.prefix or "") + (ctx.invoked_with or "")):]
                ctx.message.content = f"{ctx.prefix}{closest[0]}{rest}"
                await ctx.send(f"{ctx.author.mention} autocorrected to `{closest[0]}`")
                await self.process_commands(ctx.message)
            else:
                await ctx.send(f"{ctx.author.mention} not a command, type {PREFIX}phelp for a list of commands")
            return
        log.error("command %s failed", ctx.command, exc_info=error)
        await ctx.send(f"{ctx.author.mention} something went wrong running that command")


def main() -> None:
    from dotenv import load_dotenv
    load_dotenv()
    token = os.getenv("DISCORD_TOKEN")
    api_key = os.getenv("GTMN_API_KEY")
    if not token or not api_key:
        raise SystemExit("DISCORD_TOKEN and GTMN_API_KEY must be set (see .env.example)")
    backend = BackendClient(os.getenv("GTMN_BACKEND_URL", "http://localhost:8080"), api_key)
    bot = GTMNBot(
        backend,
        access_role_id=int(os.getenv("PR_ACCESS_ROLE_ID", DEFAULT_PR_ACCESS_ROLE_ID)),
        admin_role_id=int(os.getenv("ADMIN_ROLE_ID", DEFAULT_ADMIN_ROLE_ID)),
    )
    bot.run(token)


if __name__ == "__main__":
    main()
