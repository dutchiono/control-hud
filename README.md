# Control HUD for Android

A home-screen dashboard for websites, servers, GitHub repositories, optional official Codex pairing, and optional Claude, Grok, and Hermes status supplied by your server. This community edition starts empty and has no default server, accounts, credentials, project list, or automatic updater. Package: `app.controlhud.android`, Android 8.0+.

[Download the signed Android build and read the setup guide](https://miono.live/control-hud/). The app does not depend on that site.

## First run

1. Install a trusted build. Open **Control HUD → Settings → Add a website** or **Add a GitHub repository**. Use an HTTPS address or a public GitHub `owner/repository`. Your list stays on this phone; no account is needed.
2. Long-press the Android home screen and add **Control HUD**. Tap its gear to pin Overview, AI, Work, one website, one Codex slot, one provider, or Needs You. More details appear on larger widgets.
3. Optional: connect your own HTTPS server to add host health, work items, inventory or deployment receipts. Codex pairing is a separate, optional service on your infrastructure. See [Self-hosted setup](server/README.md).

The app reports **phone checks** separately from private server readings. Incidents deep-link to the matching in-app detail; **Copy incident** and **Share details** require your action. Work is the last report from your chosen feed, not a live list of agents across accounts. Feed-supplied arbitrary action links are not supported.

## Build

Linux or macOS, JDK 17+, Android SDK Platform 35 and Build Tools 35.0.0; zip utilities:
```sh
ANDROID_SDK_ROOT=/path/to/android-sdk ./build.sh
```
Output: `build/control-hud-debug.apk`. This generates a local development key if none exists; use a dedicated privately backed up key for any distribution, and don't reuse another app's key. A signed release update needs the same public-edition package and signer. Source exports must not contain any keystore, installable binary, setup file, or snapshot with private details.

Tests: compile the Java host tests against the compiled classes and Android API jar, putting an Android-compatible org.json implementation first on the runtime classpath. Run the bundled Node tests with `node --test server/feed.test.mjs server/codex/pairing.test.mjs`.

## Privacy and credentials

Feed and Codex scopes use different random bearer tokens. Use only your own trusted HTTPS origin. The app stores tokens using Android Keystore AES-GCM and disables Android backup. The phone sends tokens in HTTP Authorization headers, only to that scope's configured origin on fixed paths. Authenticated requests do not follow redirects. Do not commit or publish setup JSON files, dashboard snapshots, or provisioning tokens. The launcher uses local aliases or generic account labels; account emails, when available, are only shown in the app's account settings.

Provider setup: [Claude, Grok and Hermes host-side adapters](server/providers/README.md).

### Send an incident to an agent
Open an incident and choose **Send to agent**. Review the private-data-filtered prompt, then use Android’s app chooser. No clipboard or automatic message send is required. Receiving apps decide whether they accept the text and which chat they open; the widget does not guess or force a chat. **Copy details** and **Open site** remain available.

Quick connection: use [the setup-file generator or manual self-hosting guide](server/SETUP.md). Public sites and repos still need no setup.
