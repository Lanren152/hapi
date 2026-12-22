# Connectivity troubleshooting

HAPI has several valid connection paths. Most "it cannot connect" reports come
from mixing them: a phone on a LAN, a public reverse proxy, a private overlay,
and a phone VPN are different routes with different failure modes.

This page is the sanitized checklist from the Android-first fork's field work.
It contains no real hostnames, tokens or private network addresses.

## 1. Pick the shortest path

| Situation | Path | Phone VPN needed? |
|---|---|---|
| Phone and computer on the same Wi-Fi | `http://<lan-ip>:3006` | No |
| Away from home, public HTTPS entry | HTTPS reverse proxy or tunnel | No |
| Private Tailscale mesh | Tailscale IP / MagicDNS | Yes, Tailscale itself |
| Tailscale Funnel | `https://<machine>.<tailnet>.ts.net` | No |
| HAPI built-in relay | URL printed by `hapi hub --relay` | No |

Use the LAN path whenever it is available. It avoids the home uplink, the
public relay and the phone VPN entirely.

## 2. LAN checklist

1. The hub must listen beyond loopback:

   ```bash
   HAPI_LISTEN_HOST=0.0.0.0 hapi hub
   ```

   or set `listenHost` to `0.0.0.0` in `~/.hapi/settings.json`.

2. The phone and computer must be on the same subnet, not a guest network with
   client isolation.
3. The native Android build accepts plain `http` only for private or overlay
   hosts: loopback, RFC 1918, Tailscale CGNAT and `.ts.net` / `.local` /
   `.internal` names. Public plaintext URLs are rejected.
4. Pair with the companion QR or enter `http://<lan-ip>:3006` plus the access
   token manually. A hub can keep both a LAN and a public entry; switch the
   active hub instead of deleting the other one.
5. If the phone has an always-on VPN, add a bypass for the LAN ranges:

   ```text
   192.168.0.0/16
   10.0.0.0/8
   172.16.0.0/12
   ```

   A global proxy can otherwise send `192.168.x.x` into the tunnel.

## 3. Public IPv4 and CGNAT

A public-looking egress address does not prove that inbound port forwarding
works. Check the router's WAN address and the first few traceroute hops.

- `100.64.0.0/10` in the path usually means carrier-grade NAT.
- A double NAT such as `192.168.x.x` behind another `192.168.x.x` also blocks
  simple port forwarding.
- If either is present, direct `https://<public-ip>` access will not work.
  Use an outbound tunnel or a relay instead.

## 4. Public IPv6

Public IPv6 is not automatically reachable from the internet.

- Test with a controlled listener and more than one external checker.
- A carrier may intercept a port and return an HTTP error instead of forwarding
  it. An "open" result with an unexpected `403` is not proof that the service
  is reachable.
- Router IPv6 firewalls and ISP inbound filters are common.
- Do not build a production entry on one port-checker result.

## 5. Tailscale private mesh and Funnel

Useful commands on the computer:

```bash
tailscale status
tailscale ping <peer-ip>
tailscale funnel status
tailscale serve status
```

### Private mesh

The phone must run Tailscale while it needs the private path. Tailscale occupies
the Android VPN slot, so it conflicts with another always-on VPN.

If the log repeats:

```text
Handshake did not complete after 5 seconds
derp-XX does not know about peer
```

the peer is offline or is not registered on the DERP region the computer is
trying. Bring the phone online, refresh Tailscale, then retry `tailscale ping`.
The computer-to-VPS peer can be healthy while the phone peer is offline; read
the peer name, not just the word "handshake".

### Funnel

Funnel is a public HTTPS path that does not require Tailscale on the phone, but
it has hard limits:

- Only DNS names in the tailnet domain (`*.ts.net`).
- Only ports `443`, `8443` and `10000`.
- Non-configurable bandwidth limits.
- The public IPv4 edge can be unreachable on some ISPs while the IPv6 edge is
  reachable. A domain that returns both A and AAAA records may still hang on
  IPv4 before the client tries IPv6.
- Funnel is not a good primary path for large media uploads.

## 6. Cloudflare Tunnel

- Quick Tunnels do not support the SSE stream HAPI uses. Use a Named Tunnel.
- A Named Tunnel needs a Cloudflare-managed domain.
- Prefer HTTP/2 for long-lived connections:

  ```bash
  cloudflared tunnel --protocol http2 run <tunnel-name>
  ```

- Test a real upload, not only the home page. A tunnel can render the UI while
  large POSTs time out or return `524`.

## 7. HAPI built-in relay

```bash
hapi hub --relay
```

If the log stays at:

```text
initiating handshake to server
Waiting for trusted TLS certificate...
```

the relay handshake did not complete. Try the documented TCP mode:

```bash
HAPI_RELAY_FORCE_TCP=true hapi hub --relay
```

Check the relay API reachability separately. An HTTP response from the relay
domain does not prove that the tunnel handshake or the assigned URL works.

## 8. VPS reverse proxy

When using Caddy or Nginx in front of a home hub:

- Disable response buffering for SSE (`flush_interval -1` in Caddy).
- Raise the request-body limit above the base64-expanded attachment size.
- Keep the hub's `HAPI_MAX_UPLOAD_BYTES` aligned with the proxy limit.
- Test both directions: phone to proxy, and proxy to the home hub. A fast phone
  to VPS link can still be limited by a slow VPS-to-home path.
- Keep the SSH/reverse-proxy tunnel supervised; a dead tunnel looks like a dead
  hub.

## 9. Phone VPN and traffic accounting

- Routing HAPI through the VPN consumes the VPN plan's traffic.
- A per-app bypass or a direct routing rule makes HAPI use the underlying
  Wi-Fi or mobile data and does not consume the VPN plan's quota.
- On Wi-Fi, a LAN HAPI connection stays on the LAN and uses neither mobile data
  nor the VPN plan.
- VPN billing dashboards are authoritative. The client's live counters reset
  when the tunnel restarts and are not a monthly bill.

## 10. Android attachment and permission notes

- The Hub defaults ordinary attachments to 100 MiB; raise `HAPI_MAX_UPLOAD_BYTES`
  on the Hub to match the client (the Android client accepts up to 300 MiB) and
  any proxy limit. Files above 8 MiB use the streaming upload path; smaller
  payloads still use the base64 JSON envelope.
- A phone VPN can make a LAN upload slow even when the hub is local. Check the
  active hub and the VPN bypass rules first.
- Permission modes are per agent. `yolo` is a Codex-family mode; Claude uses
  `bypassPermissions`. If a remembered Codex `yolo` is restored for Claude, map
  it to `bypassPermissions` before spawning. The 0.30.7-local.276 Android build
  contains this fix.
- A failed spawn with `Session process exited before webhook` usually means the
  child rejected its launch arguments or working directory. Check the runner
  log for the exact argv and directory.

## 11. Windows test and build notes

- Vitest global setup may call `where bun`; put the Bun directory on `PATH`
  before running the full suite. Calling `bun.exe` by absolute path is not
  enough for child processes.
- Use MSYS-style paths such as `/d/tools/bun` when exporting `PATH` from Git
  Bash.
- Prefix `adb` commands with `MSYS2_ARG_CONV_EXCL='*'` when passing device paths
  such as `/sdcard/...`.
- Windows DataStore tests may fail on temporary-file rename or POSIX mode
  assertions. Treat those separately from protocol or product regressions.

## 12. Minimum diagnostic set

When reporting a connection problem, include:

```text
1. Phone network: Wi-Fi SSID / cellular, VPN on/off, VPN bypass rules
2. Active hub URL and whether it is LAN, public, Tailscale or Funnel
3. Hub listen address and port
4. `tailscale status` / `tailscale ping` result when Tailscale is involved
5. A small upload result and a large upload result
6. The exact error text, timestamp and relevant runner log lines
```

Do not paste access tokens, pairing QR contents, private keys or full session
transcripts into a public issue.
