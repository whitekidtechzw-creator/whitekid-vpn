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
