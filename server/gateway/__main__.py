"""Start the gateway: python -m gateway (from the server folder)."""

import logging
import shutil
import socket
import subprocess
import sys

import uvicorn

from .app import create_app
from .config import DEFAULT_CONFIG_PATH, load_config

log = logging.getLogger("gateway")


def tailscale_address() -> str | None:
    command = shutil.which("tailscale")
    if command is None:
        return None
    try:
        out = subprocess.run([command, "ip", "-4"], capture_output=True, text=True, timeout=5).stdout.split()
    except (OSError, subprocess.TimeoutExpired):
        return None
    return out[0] if out else None


def resolve(hosts: list[str]) -> list[str]:
    """Replace the word "tailscale" with this PC's Tailscale address, or drop it when there is none."""
    resolved = []
    for host in hosts:
        address = tailscale_address() if host == "tailscale" else host
        if address is None:
            log.warning("no Tailscale address found; a phone cannot reach the gateway until Tailscale is running")
        elif address not in resolved:
            resolved.append(address)
    return resolved


def bind(hosts: list[str], port: int) -> list[socket.socket]:
    sockets = []
    for host in hosts:
        family = socket.AF_INET6 if ":" in host else socket.AF_INET
        try:
            sockets.append(socket.create_server((host, port), family=family))
            log.info("listening on http://%s:%d/v1", f"[{host}]" if ":" in host else host, port)
        except OSError as e:
            log.warning("cannot bind %s:%d (%s); skipping this address", host, port, e)
    return sockets


def main() -> None:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
    cfg = load_config()
    sockets = bind(resolve(cfg.server.hosts), cfg.server.port)
    if not sockets:
        sys.exit("no address could be bound; check server.hosts in config.toml")
    # A log file can be shared by mistake, so the token shows only in a console window.
    shown = cfg.token if sys.stderr.isatty() else "(hidden in log files)"
    log.info("bearer token (from %s or SAYTYPE_TOKEN): %s", DEFAULT_CONFIG_PATH, shown)
    log.info("llm backend %s, model %s", cfg.llm.backend.value, cfg.llm.model)
    server = uvicorn.Server(uvicorn.Config(create_app(cfg), log_level="info"))
    server.run(sockets=sockets)


if __name__ == "__main__":
    main()
