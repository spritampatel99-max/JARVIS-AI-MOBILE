# Phone-PC Link — operate your PC from JARVIS anywhere

Goal: leave the PC switched on at home, travel somewhere else with the phone (for example the
village, on mobile data), and still operate the PC through JARVIS — with no USB cable and no shared
Wi-Fi network between the two devices.

## How it works

```
Phone (JARVIS app, Prefs > Phone-PC link)
   │  one persistent connection, length-prefixed JSON frames
   ▼
Tailscale tunnel (WireGuard, encrypted, over any internet)
   │  phone on mobile data · PC on home broadband — different networks are fine
   ▼
PC: uv run python -m jarvis.phone_link serve
```

- The PC agent listens on TCP port 8799 and prints a 6-digit pairing code.
- The phone connects to the PC's Tailscale address (`100.x.x.x:8799`) with that code. Requests
  carry the code as a token; a wrong code is refused.
- Phone → PC: `ping`, `status`, `message`, `notify`, `speak`, `open-url`, `open-file`.
  `speak`/`open-*` can require a confirmation at the PC console (`--require-console-confirm`);
  by default the pairing code alone allows them, so treat the code like a password and stop the
  server when you do not need it.
- PC → phone: while the server runs, typing `notify <text>` or `speak <text>` at its console
  pushes a notification / spoken message to the phone over the same connection.
- The phone reconnects with backoff. Android may stop the connection if the JARVIS app is
  force-stopped; just reopen Prefs > Phone-PC link and tap Start again.

Same-room fallback (no internet at all): the desktop agent also has a Bluetooth LE client
(`scan`/`ping`/`status`/`notify`/`speak`/`listen` commands) for a phone-side BLE peripheral.
The phone-side BLE peripheral is not built yet; the internet link above is the supported path.

## One-time setup (both devices need internet once)

1. **PC:** open the desktop Link app from the JARVIS folder:
   `uv run python -m jarvis.phone_link app`. It starts the server and shows the pairing code and
   the addresses to enter on the phone (Tailscale first). The same server runs headless with
   `uv run python -m jarvis.phone_link serve` instead. The desktop app remembers the code and
   port between runs (`data/phone_link.json`) and can be asked to **New code** at any time.
2. **Tailscale on the PC:** install from <https://tailscale.com/download>, sign in (create the
   free account yourself — JARVIS never handles it). In the Tailscale window (or
   `tailscale ip -4`) read the PC's `100.x.x.x` address.
3. **Tailscale on the phone:** install the Tailscale app from the Play Store, sign in with the
   same account, and turn the VPN on.
4. **Phone:** open JARVIS → Prefs → **Phone-PC link**, enter `100.x.x.x:8799` and the pairing
   code, tap **Start link**. The state line should read `Connected to …`.
5. Test with **Ping PC**, then type a message and tap **Send message to PC** — it appears in the
   PC server console.

Anywhere else with mobile data, the same connection works: the phone only needs the Tailscale
VPN switched on. On the home Wi-Fi you can also use the PC's LAN address instead of the
Tailscale one; the code and server are the same.

## Security notes

- Tailscale traffic is WireGuard-encrypted and only devices on your tailnet can reach the PC's
  `100.x.x.x` address; the link server itself is not exposed to the public internet by this setup.
- The pairing code is a second factor inside the tunnel. Change it by restarting the server
  without `--code` (a new one is printed), or pass `--code` to fix your own.
- `open-file` only opens paths that exist on the PC and, like `speak` and `open-url`, can be made
  to ask for a `y` at the PC console with `--require-console-confirm`. With that flag on, requests
  wait for someone at the PC — useless when you are away, useful when the PC is shared.
- The protocol (`:core` `LinkProtocol.kt` ↔ desktop `jarvis.phone_link`) is transport-shaped:
  the same frames can later run over a relay or LAN address without changing either side.

## References this design follows

- **Your GitHub desktop JARVIS (`ankitjha67/JARVIS`, `src/jarvis/phone.py`)** already has a
  hardened *home-network* phone access server (v1.5.0): pairing started on the computer, a
  single-use short-lived code, secrecy by hashed tokens, attempt rate limits, binding one private
  address instead of every interface, and approvals never granted from the phone. This Link adopts
  the same shape for the anywhere case: bind the Tailscale address only when the PC has one,
  lock out pairing attempts (10 wrong codes per 10 minutes per address), and keep a
  console-confirmation option for speak/open actions. Planned next hardening, mirroring upstream:
  exchange the short-lived code once for a long-lived random device token (only its hash stored
  on the PC) instead of reusing the code as the token.
- **The desktop repo's bundled Android companion** (`android/…/JarvisClient.kt`) connects over
  WebSocket with an `/api/pair` token handshake, a `hello` frame, and exponential-backoff
  reconnect — the same lifecycle the phone's Link service uses (hello event on connect, backoff
  reconnect, state reported to the screen).
- **Tailscale docs** (tailscale.com/kb): install the client directly on each device for
  end-to-end encryption (subnet routers are for devices that cannot run it); keep clients updated;
  for an always-on PC, disable node key expiry in the admin console or re-authenticate before
  trips, or the tunnel silently stops working.
- **bleak** (github.com/hbldh/bleak) is a GATT *client* only on every platform — so for the
  same-room Bluetooth fallback the phone must be the GATT peripheral (advertiser/server) and the
  PC the central, which is how the desktop BLE client commands are written.
