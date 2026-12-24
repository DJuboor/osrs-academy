# /// script
# requires-python = ">=3.12"
# dependencies = ["aiohttp"]
# ///
"""The page and a WebSocket relay to a world, on this machine: serve.py DIR PORT WORLD, the world's agent layer (deploy/config.py url). For trying a build
against a world whose own WebSocket listener is off; it connects to that one world's host and nothing else."""
import asyncio, pathlib, sys
from urllib.parse import urlsplit
from aiohttp import ClientSession, WSMsgType, web

root, port, world = pathlib.Path(sys.argv[1]).resolve(), int(sys.argv[2]), sys.argv[3].rstrip("/")
allowed = urlsplit(world).hostname


async def relay(request: web.Request) -> web.WebSocketResponse:
    to = int(request.match_info["port"])
    if not (43594 <= to <= 43694 and request.match_info["host"] == allowed):
        raise web.HTTPForbidden()
    ws = web.WebSocketResponse()
    await ws.prepare(request)
    r, w = await asyncio.open_connection(allowed, to)

    async def down() -> None:
        while data := await r.read(65536):
            await ws.send_bytes(data)
        await ws.close()

    task = asyncio.create_task(down())
    async for m in ws:
        if m.type == WSMsgType.BINARY:
            w.write(m.data)
            await w.drain()
    task.cancel()
    w.close()
    return ws


async def agent(request: web.Request) -> web.Response:
    """The world's agent layer (prices, news), which is on the page's own address in public too."""
    async with ClientSession() as c, c.request(request.method, f"{world}/{request.match_info['path']}", params=request.query, data=await request.read(),
                                            headers={k: v for k, v in request.headers.items() if k.lower().startswith(("x-academy-", "content-type"))}) as r:
        return web.Response(status=r.status, body=await r.read(), content_type=r.content_type)


async def file(request: web.Request) -> web.StreamResponse:
    p = (root / (request.match_info["path"] or "index.html")).resolve()
    if not p.is_relative_to(root) or not p.is_file():
        raise web.HTTPNotFound()
    return web.FileResponse(p, headers={"Cache-Control": "no-store", **({"Content-Type": "application/wasm"} if p.suffix == ".wasm" else {})})


app = web.Application()
app.add_routes([web.route("*", "/agent/{path:.*}", agent), web.get("/wire/{host}/{port}", relay), web.get("/{path:.*}", file)])
web.run_app(app, host="127.0.0.1", port=port, print=None)
