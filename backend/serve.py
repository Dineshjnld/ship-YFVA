"""Both loopback listeners share the same lease in one process."""

import asyncio
import os
import secrets
import uvicorn
from .main import ROOT, app, public
from .mobile import mobile


async def serve():
    for key in ("OMNIDOT_OPERATOR_KEY", "OMNIDOT_WEBHOOK_KEY"):
        if len(os.environ.get(key, "")) < 32:
            raise SystemExit(
                f"Set {key} using a random secret of at least 32 characters."
            )
    if secrets.compare_digest(
        os.environ["OMNIDOT_OPERATOR_KEY"], os.environ["OMNIDOT_WEBHOOK_KEY"]
    ):
        raise SystemExit("Configure distinct operator and webhook keys.")
    servers = [
        uvicorn.Server(
            uvicorn.Config(
                application,
                host="127.0.0.1",
                port=port,
                access_log=False,
                proxy_headers=False,
            )
        )
        for application, port in ((app, 8765), (public, 8766))
    ]
    mobile_dir = ROOT / ".local/mobile"
    if (mobile_dir / "bridge.crt").is_file() and (mobile_dir / "bridge.key").is_file():
        servers.append(
            uvicorn.Server(
                uvicorn.Config(
                    mobile,
                    host="127.0.0.1",
                    port=8767,
                    ssl_certfile=str(mobile_dir / "bridge.crt"),
                    ssl_keyfile=str(mobile_dir / "bridge.key"),
                    access_log=False,
                    proxy_headers=False,
                )
            )
        )
    jobs = [asyncio.create_task(server.serve()) for server in servers]
    try:
        await asyncio.wait(jobs, return_when=asyncio.FIRST_COMPLETED)
    finally:
        for server in servers:
            server.should_exit = True
        await asyncio.gather(*jobs)


if __name__ == "__main__":
    asyncio.run(serve())
