# Security

SayType passes what you say to a command-line agent on your PC, so the boundary between speech and commands matters. [server/README.md](server/README.md#security-model) describes how the gateway keeps a transcript from ever running anything.

## Report a problem

Use **Security > Report a vulnerability** on this repository. Please do not open a public issue for a vulnerability.

Reports about these are especially useful:

- a transcript that makes the gateway run a tool, read a file or reach the network
- a `/v1` route that answers without the token
- the bubble or the keyboard reading a password field or a field marked sensitive
- text inserted into a different field from the one you dictated into

## Run it safely

- Keep the gateway on `127.0.0.1` and your Tailscale address. Do not bind `0.0.0.0` or forward its port. It speaks plain HTTP and relies on Tailscale for encryption.
- `server/config.toml` holds your token. Git ignores it. To replace the token, delete the `token` line and restart the gateway, then paste the new one into the app.
