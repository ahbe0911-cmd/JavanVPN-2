## 2.3.0 — 2026-12-29

- Bounded protocol-interleaved smart probe windows (12 workers, early shortlist, deferred fallback); cache fresh positive endpoints on the same network and prioritize the previous successful account.
- Tune engine deadlines and verify all native VPN tunnels with HTTPS, with an alternate endpoint.
- Refined original emerald dashboard, protocol cards, traffic cards, navigation, server tabs and settings.
- Add Cloudflare One organizational enrollment handoff using the documented mobile URI. Credentials remain in the official Agent; external VPNs are not raced or treated as internal tunnels. Keep local WARP profile import intact.

## 2.2.0 — 2026-12-29

- Add independent Smart Connect alongside manual selection: scan all imported OpenVPN, Xray, WireGuard and WARP accounts in eight parallel probes, deduplicate targets and rank by latency.
- Validate the Xray outbound with its native HTTPS probe; OpenVPN/WireGuard/WARP require real negotiated connectivity and an HTTPS check on the VPN network.
- Cancellable, bounded fallback across protocols, with previous-engine shutdown confirmation, explicit user-stop respect, and preservation of the saved manual profile.
- No built-in WARP credentials or automatic Cloudflare account enrollment.

## 2.1.0 — 2026-12-29

- Restore native Xray via libXray v26.12.22 with pinned digest, dedicated VPN process, encrypted subscription storage, manual profile selection and safe subscription refresh.
- Four home/server protocol selectors, compact responsive connection dashboard, corrected power-ring geometry and visible states; keep all four navigation destinations.
- Eight concurrent bounded latency probes; preserve recent samples across navigation.
- WARP retains private local WireGuard config import; no automatic third-party Cloudflare registration or key export.

# 2.0.0 — Commercial UI

- Original forest-green animated UI; existing menu structure preserved.
- Manual selection, separate WARP tab, private encrypted standard WireGuard profile import.
- Bounded TCP/ICMP measurements, in-memory cache, faster handshake polling.
- Stable engine pins retained after checking official releases; Android build and device validation required.

# Javan VPN 0.6.0

- Persist a versioned, private installed-app catalog and reuse it immediately on startup.
- Reconcile package IDs and timestamps in the background; only classify new, updated, or explicitly invalidated packages. Read icons lazily on the split-tunnel page.
- With a valid cache, connect immediately even during refresh. On the first run only, a tap queues one cancellable connection; failed refresh keeps the last valid cache.
- Preserve manual direct/force-VPN choices and the pinned OpenVPN connection implementation. A changed exclusion policy applies on the next connection; no forced disconnect.
- Original light cobalt/teal interface, orbital connection button, high-contrast state badges, four-tab navigation and manual catalog refresh.

# Javan VPN 0.2.0

- New original light dashboard with central connection toggle, animated transient state, profile picker and separate settings.
- Fix blocked connection: LaunchVPN requires Intent.ACTION_MAIN; the first dashboard omitted it. Real authorization, credential and connection flows are still handled by upstream.
- Quick access to logs, preserved per-profile exclusions. Connection behavior must still be verified on a real device with actual server credentials.
- Debug APKs signed in separate CI runs may require uninstall/reinstall (save the original OVPN profiles first).

