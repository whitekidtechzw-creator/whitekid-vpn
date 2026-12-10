# Whitekid VPN 3.0.0: "Instant DNS"

**DNS (the slow part)**
- Fast DNS: lookups are answered instantly (FakeDNS) and the server resolves the real name. No lookup waits for the tunnel any more. Works for VLESS, VMess, Trojan, Shadowsocks, SSH, SSL and SlowDNS.
- Self-test after connecting: if Fast DNS fails end to end, the session falls back to plain DNS by itself. Settings has a Fast DNS switch.
- Server-name lookup now asks all resolvers at once (was one by one, 2 s each) and caches for 5 min.
- Android Private DNS (DoT) and QUIC are refused inside the tunnel so apps fall back instantly. Warning shown if Private DNS is pinned to a hostname.
- IPv6 always goes into the tunnel (no leaks, no waiting on dead IPv6).

**New UI**: dark, three tabs (Connect, Servers, Settings), big power button, live stats.

**Stability**: DNS self-test, battery-optimisation and Always-on VPN shortcuts, existing auto-reconnect / failover / kill switch kept.

**Removed**: Labs tools, themes, PIN lock, history/insights, QR/file creator, SSL catalog browser, splash/welcome/update dialogs. Protocols and import still work.

Not compiled here. If the build fails, send me the first red line of the log.

## 3.1.0
- Add a server: removed the paste/import card. Free Cloudflare WARP and Enter details remain.
- Servers tab: new "Import file" button (.wkp files). Opening a .wkp from Telegram/Files, or copying a server link, still opens an import prompt.
- Light mode, with Settings > Appearance (Follow phone / Light / Dark).
- Stability: crashes are written to Connection logs; the connection supervisor survives unexpected errors; the VPN service always enters foreground mode on start; corrupt saved data can't crash startup; big files can't run the app out of memory.

## 3.2.0
- Auto-pick a working server: when a server keeps failing (or its login is refused) the app moves through your other servers, best track record first, until one connects. Settings > Connection > Auto-pick a working server.
