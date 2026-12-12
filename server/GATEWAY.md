# Host Control HUD with Gateway for Agents

Gateway is **optional**. Use it to deploy and maintain the feed on your own server. The Android app talks to **your HTTPS feed**, not the Gateway API. A Gateway login, SSH key, or Gateway API key does not belong in the app. For only public website and GitHub checks, skip this entire guide.

## 1. Connect your server to Gateway

In [Gateway](https://trygateway.sh/), add your Linux server's hostname, SSH port and intended user. Prefer a dedicated SSH user and the server-specific key from the SSH identity tab; install that **public** key on the intended account and verify it can connect. Keep any required sudo grants narrow. [Official Gateway setup](https://trygateway.sh/docs/#getting-started)

## 2. Put the feed on that server

Use your own repository checkout, an unprivileged `control-hud` service user, and Node 20+. Start with the [read-only feed instructions](README.md#optional-read-only-work-and-host-feed).

- Copy the sample snapshot into a private directory outside the web root. Set `generatedAt` to the date that content was actually observed. Publish future snapshots by atomic rename.
- Generate a new 64-character hex token on your own machine. Use Gateway's stored values to deliver it to the server without pasting it into an agent chat, deployment command, or GitHub. For the token's server-side use, save it in a service-readable protected env file as `CONTROL_HUD_FEED_TOKEN`. If a stored file is required, create the full env file locally, save its contents as a **file** value in Gateway, then have Gateway write it to the exact private service path. [Gateway secrets and parameters](https://trygateway.sh/docs/parameter-store/)
- Give the service `CONTROL_HUD_FEED_FILE` (absolute snapshot path) and run `node server/feed.mjs`. The listener should stay on loopback, default port `8765`. Supervise it with your existing service manager.
- On your own HTTPS host or VPN-only HTTPS name, proxy only `GET /control-feed/tasks.json` to that listener. Preserve the Authorization header, do not redirect it, disable caching, and don't log Authorization, secrets, or the response body. Do not expose the loopback port or serve the private directory as static files.

### Suggested request for your Gateway-connected agent

> On my selected server, set up the Control HUD read-only feed from my chosen checkout as its own unprivileged service. First show the exact host, service user, HTTPS hostname and paths. Use my named Gateway stored file for the feed token; never print it. Keep the listener local and test anonymous HTTP 401 before showing me what to enter on Android. Don't change DNS, enable new schedules, or touch other services unless I ask.

## 3. Connect Android and verify

Open **Control HUD → Settings → Server → Connect**. Enter your own HTTPS origin (for example, `https://hud.example.org`) and the **feed token** you created. Tap **Refresh**. An anonymous GET should return `401`; a successful app sync should show your snapshot's actual observation time. If the feed is reachable but observations are old, fix the publisher; reloading the page will not change their age.

## 4. Optional AI connections

- **Codex:** follow the [separate Codex bridge setup](README.md#optional-codex-quota-bridge). Run it under a separate unprivileged user, keep profiles private and use new, distinct bridge tokens. Approval happens at OpenAI, not in Gateway.
- **Claude, Grok, Hermes:** follow the [provider adapter guide](providers/README.md). Configure credentials on the same trusted host through protected files or Gateway stored values, then publish the separate provider snapshot. Keep the feed token and provider credentials separate. These steps do not require or install any recurring job.
- View deploy and feed changes in your own Gateway Jobs. Do not grant anyone access to your Gateway account, and never share a phone setup file containing tokens.

Advance from one feed to provider adapters only after the anonymous/authenticated feed check passes.
