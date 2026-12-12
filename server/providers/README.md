# Optional provider readings for Control HUD

These host-side adapters issue only read-only GETs, only when explicitly configured. No provider account credentials go into the Android app, feed response, logs, or version control. Running once does not install a job or change a provider. Without configuration, all three rows say unavailable rather than showing zeros or made-up meters.

| Provider | Signal | Not implied |
| --- | --- | --- |
| Claude Code | Sanitized 5-hour and 7-day plan windows from the application's official status-line JSON, only when supplied. Captured samples expire after 30 minutes and reset windows are never extrapolated. Remaining whole percent is conservatively rounded down. | Claude API credits, Claude web-only accounts, session context limits, or access to login tokens. |
| Claude API (optional) | Organization Messages usage report: previous complete UTC day's uncached input, cache-read input and output tokens. A partial or rejected report is unavailable. | Consumer quota, spend, cost or how many messages remain. |
| Grok API (optional) | Number of distinct language model IDs accessible to the configured API key. No model is invoked. | Consumer/Grok subscription quota, billing balance, or successful inference. |
| Hermes (optional) | Status of the configured same-host API on GET /health. | Readiness, jobs, LLM access or quota. No agent commands, internal records, or restarts. |

## Setup

- **Hermes:** If the Hermes API is already bound to loopback, set HUD_HERMES_PORT (for example 8642). Configure no port if you do not run it. Don't expose Hermes to the internet for this.
- **Grok:** Opt in by setting XAI_API_KEY or XAI_API_KEY_FILE. Without it, no network request.
- **Claude API:** Opt in by setting ANTHROPIC_ADMIN_API_KEY or ANTHROPIC_ADMIN_API_KEY_FILE. Use only in an owner-controlled runner; admin keys are privileged. Skip unless you explicitly need team reporting. It's independent of Claude Code.
- **Claude Code:** In a dedicated 0700 directory, add the following to your own existing status-line command or compose it with your current status line. Do not replace it unknowingly. Point the explicit HUD_CLAUDE_SAMPLE setting at the same owner-readable export. Run the adapter as that owner if you want it read locally. The hook uses only data supplied on stdin; it never opens a Claude settings, session, cache, transcript, OAuth file or browser profile.

    python3 /opt/control-hud/providers.py --capture-claude-statusline /private/owner/claude-hud.json

Env *_FILE paths must be regular, same UID, non-symlink, 0600 or stricter. Never put these paths or values in the phone setup.

## Existing authenticated HUD feed

Run this explicitly, or from your already-approved owner-side snapshot production step. It changes only the separate bounded provider file—not task/host timestamps.

    python3 providers.py --output /private/hud/providers.json

Set CONTROL_HUD_PROVIDER_FILE to that absolute path in the **authenticated** self-hosted feed only. Output is written by atomic rename, max 8192 bytes, mode 0600 by default. Use --group-readable only for a trusted existing feed group, with an appropriate setgid private directory (2750) owned by the exporter. Parent must be a directory owned by the exporter and not group writable or accessible to others. Never place the file in a public docroot. An operator check can run python3 -m unittest -v with fixture data only. No schedule is installed or needed for one-shot use.

## Primary sources

- Claude Code status line: https://code.claude.com/docs/en/statusline
- Anthropic Usage API: https://platform.claude.com/docs/en/api/admin/usage_report/retrieve_messages
- Grok API models: https://docs.grok.com/developers/rest-api-reference/inference/models
- Hermes API health: https://hermesagent.com/docs/user-guide/features/api-server
