# Connect a server to Control HUD

Public website and GitHub checks don't need a server. There is no shared Miono feed: the Miono.live page is for downloads and help, and the app starts without a server. If you want private readings, connect a feed you run or have permission to use.

Run as the normal account that will serve the feed. You need the Control HUD source, Node.js 22+, and a dotted HTTPS hostname your phone can reach (for example, `hud.example.com`, including through a trusted VPN). The setup helper does not install anything, contact your network, manage certificates/DNS, or give the phone SSH access.

```sh
node server/setup.mjs https://hud.example.com
node --env-file="$HOME/.control-hud/feed.env" server/feed.mjs
```

That creates one private directory (0700) and never overwrites an existing setup. Use `--dir /absolute/private/new-directory` if you want a different location and `--port 8766` if port 8765 is busy. Keep it outside your web root, shared folders and Git checkout. The three files are:

- `control-hud-phone.json`: private bearer pairing file. Transfer to your phone privately and choose **Settings → Server → Connect → Import setup file**. Never paste it in public, put it on a website, or add it to Git. Remove transfer copies when you finish.
- `feed.env`: same bearer token and local file/port settings for the feed. Keep it on this host, readable only by the account running Node. The app doesn't receive it.
- `tasks.json`: valid empty sample to replace with your own trusted snapshot writer. Replace atomically; an empty sample is not a health check or proof of monitoring.

The Node service binds only to `127.0.0.1`. The port should not be opened on the firewall. Run it using your existing process manager if you want it to persist across reboots; the helper intentionally does not install one. The bearer protects read access only and cannot execute commands.

## Path A: Use an existing HTTPS reverse proxy

Proxy only the existing authenticated endpoint on the hostname you supplied. Keep the original authorization header, don't cache responses or log the header, and never use a redirect or public static file alias for the feed.

In the relevant Nginx **HTTPS** virtual host:

```nginx
location = /control-feed/tasks.json {
    access_log off;
    proxy_cache off;
    proxy_set_header Authorization $http_authorization;
    proxy_pass http://127.0.0.1:8765;
}
```

Keep other sites/paths unchanged and use your normal validate/reload procedure. Use the certificate the phone already trusts for that host.

## Path B: Dedicated Caddy HTTPS hostname

If you already run Caddy, add a separate site block after preparing the host and its DNS in your usual way. Caddy can obtain TLS when your deployment satisfies its usual certificate requirements. The Node setup helper does not perform those operations.

```caddy
hud.example.com {
    handle /control-feed/tasks.json {
        reverse_proxy 127.0.0.1:8765
    }
    handle {
        respond 404
    }
}
```

Do not configure custom logs that include Authorization, and do not place pairing files under any file server. If you're using a trusted private VPN hostname, the phone must be on that VPN and trust its HTTPS certificate; the app still requires HTTPS.

## Verify and pair

Before importing, a GET without authorization to the exact HTTPS URL `https://hud.example.com/control-feed/tasks.json` should return **401**. This is expected for that anonymous check. If it returns 200 without a bearer, stop: your proxy is not protecting the feed. Fix origin or certificate errors at the proxy rather than disabling TLS checks.

1. Choose **Import setup file (fastest)** and select the private JSON file. In **Review connection**, check that **Server feed** shows your HTTPS origin, then tap **Connect**. If your feed is already set up, choose **Enter address and token** instead.
2. If you see **“That server did not accept the feed token.”**, the app has not saved the attempted connection. Check the HTTPS origin and use the matching setup file or feed token from that same server. Keep the file and token private.
   If you are changing servers, the notice **Server connection unchanged** means the existing feed is still saved. Cancel an invalid address or retry with the final HTTPS origin. Fix a redirect at the proxy; the app does not follow it with your token. You do not need to disconnect a working feed before trying a replacement.
3. After a successful check, **Settings → Server** shows **Server · Set up** or **Server · Connected**. Tap **Refresh** if needed, then open **Work** for your feed’s last reported snapshot. The helper’s default sample has no Work items until your publisher supplies them.

To check entirely locally with a test-only token and no external network requests, run `node --test server/setup.test.mjs`.

Do not add Codex or other provider tokens to the phone file unless following their separate integration instructions. This basic connection does not set up those providers.
