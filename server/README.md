# Self-hosted setup

Neither component is needed to track public sites and GitHub repositories. Use a trusted HTTPS certificate; the Android app does not disable certificate or hostname validation. Hostnames should be resolvable by your phone. Private network/VPN-only access is preferred, particularly for Codex pairing and work telemetry.

## Optional read-only work and host feed

Node 20+, an unprivileged service account, and a reverse proxy are recommended.

- Place a copy of `sample-snapshot.json` in a private directory. Update its `generatedAt` to the actual UTC timestamp as you publish new content. Use an atomic rename to replace this file.
- Set `CONTROL_HUD_FEED_FILE` to its absolute path and `CONTROL_HUD_FEED_TOKEN` to a new, secret 64-character lowercase hex token (generate it with `openssl rand -hex 32` and keep it in a protected environment file or your secret manager). Do not reuse another token.
- Run `node server/feed.mjs`. It only listens on 127.0.0.1:8765 by default (optional `CONTROL_HUD_FEED_PORT`). Your proxy should forward only `GET /control-feed/tasks.json` for this service and preserve the Authorization header. Require HTTPS without redirecting the authenticated route. Do not log Authorization or response bodies.
- In Settings → **Connect** under Server, enter the HTTPS *origin* (for example, `https://hud.example.org`) and the token. No path, query, username or password. **Refresh** requests a check.

Snapshot v1 requires `generatedAt` (ISO-8601 UTC) and `tasks` (up to 100, each with `id`, `title`, `status` of `working|blocked|done`, and optional `note`). Optional `server` has `label`, `observedAt`, `diskPercent`, `memoryPercent`, `load1m`, `sites` and `alerts`. Use `sites:[]` / `alerts:[]` when none; site rows use `label,url,state,note`; alert rows use `title,summary,observedAt`. Fresh, authenticated feed inventory can add plain HTTPS targets to local watchlists. Optional `deployment_receipts` follow `DeploymentReceipts.java`; positive live verification requires an actual runtime commit and check time. No data is fabricated and the sample server does not collect metrics automatically.

## Optional Codex quota bridge

Use the official OpenAI Codex CLI on PATH and Node 20+. Run on a trusted owner-managed host, behind a VPN or authenticated private network. Each account uses its own service-owned 0700 profile directory. Never reuse a production agent's home, inherit untrusted plugins or tools, or configure an API key/session token to share with the Android app.

Set the following private environment variables (replace all example names and paths):
- `CONTROL_HUD_CODEX_ORIGIN`: HTTPS origin the phone will call. Use a distinct hostname from the work feed if desired. Leave off a trailing slash in the bridge env.
- `CONTROL_HUD_CODEX_SLOT1_HOME`, `CONTROL_HUD_CODEX_SLOT2_HOME`: absolute, distinct private profile paths.
- `CONTROL_HUD_CODEX_DYNAMIC_ROOT`: an absolute private directory for additional isolated account profiles.
- `CONTROL_HUD_CODEX_PAIRING_TOKEN`, `CONTROL_HUD_CODEX_STATUS_TOKEN`: two different private values, each a fresh `openssl rand -hex 32` token, also different from the feed token.
- `CONTROL_HUD_CODEX_TLS_CERT`, `CONTROL_HUD_CODEX_TLS_KEY`: TLS PEM paths. `CONTROL_HUD_CODEX_BIND` defaults to loopback. Run as an unprivileged user with a same-origin HTTPS reverse proxy or use a nonprivileged port explicitly in the origin; preserve the Host header as configured. `CONTROL_HUD_CODEX_MAX_SLOTS` can bound profiles; the Android app accepts up to 32.

Run `node server/codex/pairing.mjs`. Restrict incoming clients and rate-limit before rollout. It exposes only fixed pairing/status paths. It does not expose a shell, incident launcher, third-party chat composer, or API for agent activity. Create a private one-time local JSON file, import it in **Settings → Set up your own Codex bridge**, then delete the copy from Downloads.

```json
{
  "version": 1,
  "codexPairingOrigin": "https://codex-hud.example.org",
  "codexPairingToken": "<your private pairing token>",
  "codexStatusToken": "<your separate status token>"
}
```

Tap **Connect**, request a code, and enter it only on the exact official OpenAI device page the app opens. Eligibility requires device-code authorization permitted for each account. The separately scoped meter endpoint supplies 5-hour/weekly readings only when valid and comparable. Bridge tests use mocks; the community package ships with no connected accounts or provisioned service.
