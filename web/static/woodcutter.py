# SPDX-License-Identifier: MIT
# /// script
# requires-python = ">=3.10"
# dependencies = ["mcp>=2.3,<3"]
# ///
"""Chops trees where the character stands, banks the logs at the nearest bank and walks back.
Keep it beside bot.py. uv run woodcutter.py "Robin@express" 2 (two full packs)"""

import asyncio
import sys

from bot import connect


async def main(character, packs=1):
    async with connect() as tool:

        async def call(name, /, **args):
            return await tool(name, character=character, **args)

        async def travel(to):
            # One travel_to walks for 40 seconds at most: in_progress and in_danger both mean call again.
            while True:
                trip = await call("travel_to", x=to["x"], y=to["y"], z=to["z"])
                if trip["result"] == "arrived":
                    return
                if trip["result"] not in ("in_progress", "in_danger"):
                    raise RuntimeError(f"{trip['result']}: {trip['reason']}")

        await call("login")
        home = await call("observe")
        for pack in range(1, packs + 1):
            while (await call("observe", kinds=[]))["freeSlots"] > 0:
                await call("interact", target="Tree", option="Chop down")
            nearest = (await call("find", name="Bank booth", option="Open"))["nearest"]
            await travel(next(booth for booth in nearest if booth["reachable"]))
            banked = await call("bank_deposit", item="Logs", amount=28)
            print("Pack", pack, "banked:", banked["deposited"])
            await travel(home)
        await call("logout")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        raise SystemExit('Usage: uv run woodcutter.py "Robin@express" 2')
    asyncio.run(main(sys.argv[1], int(sys.argv[2]) if len(sys.argv) > 2 else 1))
