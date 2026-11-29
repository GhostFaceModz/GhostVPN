<p align="center">
  <img src="assets/brand/app-icon-1024.png" alt="GhostVPN" width="192">
</p>

# GhostVPN

A private WireGuard tunnel for you and a few friends. It is not a public VPN service. The server is a small Ubuntu VM you control. The Windows and Android apps are a friendly front door: one big connect button, and they drive the official WireGuard tunnel instead of inventing their own cryptography.

Once a device is enrolled, the app connects automatically when you open it. Version 1.7.3: open the app and you are connected, with no invite or setup (the official builds carry the access code for the owner's server, built in at release time and never stored in this repo). It also stops saved "trusted Wi-Fi" lists from keeping a PC disconnected, and shows every page name in the Windows rail so Tools is easy to find. Version 1.7.2 fixed the Windows installer: it is now a one-click installer that replaces any older GhostVPN (including leftovers from 1.0 to 1.3) and opens the app when it finishes. Version 1.7.1 added one-tap invites: an admin creates a one-time link in the Invite tab and shares it, and the friend taps it to install, join and connect. Version 1.7 adds a Tools section in the glass footer (Android) and side rail (Windows): a QR scanner that checks a link before it opens, a link checker (local heuristics plus the public OpenPhish feed), a Wi-Fi scanner, a permission scanner on Android, breach alerts, and a game booster. New devices join with a one-time invite from an admin. Existing devices keep working when you update. Version 1.6 already shipped the live map, ping overlay, admin controls, Disconnect from the notification or tray, scheduled VPN, custom DNS with per-device family filters, per-app (Android) and per-day traffic, speed boost, achievements, backup and restore, and shortcuts to GhostFlix and GhostGames.

Version 1.5 added the floating glass dock (Android) and glass rail (Windows), a full-width layout for phones and unfolded foldables, auto-reconnect with drop alerts, a server picker, split tunnelling, friend profiles, usage history, reaper themes, an app lock, one-tap updates and admin that unlocks itself on your own devices.

![Home on Windows](docs/screenshots/desktop-home.png)

## Downloads

Get **v1.7.3** from the [latest release](https://github.com/GhostFaceModz/GhostVPN/releases/latest) page, or use the pinned v1.7.3 links.

- Windows installer: [latest](https://github.com/GhostFaceModz/GhostVPN/releases/latest/download/GhostVPN-Setup-1.7.3.exe) · [v1.7.3](https://github.com/GhostFaceModz/GhostVPN/releases/download/v1.7.3/GhostVPN-Setup-1.7.3.exe)
- Android app: [latest](https://github.com/GhostFaceModz/GhostVPN/releases/latest/download/GhostVPN-1.7.3.apk) · [v1.7.3](https://github.com/GhostFaceModz/GhostVPN/releases/download/v1.7.3/GhostVPN-1.7.3.apk)
- Server bundle: [latest](https://github.com/GhostFaceModz/GhostVPN/releases/latest/download/ghostvpn-server.tar.gz) · [v1.7.3](https://github.com/GhostFaceModz/GhostVPN/releases/download/v1.7.3/ghostvpn-server.tar.gz)

## Screenshots

These are renders of the real app code (Electron renderer in headless Chrome; Android Compose screens through Robolectric and Roborazzi) filled with sample numbers.

New in 1.7.3: open the app and it enrols and connects by itself (no invite, no paste), Tools labelled in the Windows rail, and trusted Wi-Fi no longer blocks connect on open. New in 1.7.2: a one-click Windows installer that replaces older installs and launches GhostVPN when it finishes. New in 1.7.1: one-tap invites, real logos for the linked Ghost apps, and a more premium glass UI.

<p>
  <img src="docs/screenshots/android-invite.png" alt="Android: create a one-time invite" width="200">
  <img src="docs/screenshots/android-invite-pending.png" alt="Android: pending invites with Revoke" width="200">
  <img src="docs/screenshots/android-join.png" alt="Android: join with an invite" width="200">
  <img src="docs/screenshots/android-home-map.png" alt="Android: linked Ghost apps with logos" width="200">
</p>

New in 1.7: Tools in the glass footer and rail — link checker, QR scanner, Wi-Fi scanner, Android permission scanner, breach alerts, and game booster.

<p>
  <img src="docs/screenshots/android-tools.png" alt="Android Tools" width="200">
  <img src="docs/screenshots/android-tools-link.png" alt="Android link checker blocking an unsafe URL" width="200">
  <img src="docs/screenshots/android-tools-wifi.png" alt="Android Wi-Fi scanner with an open-network warning" width="200">
  <img src="docs/screenshots/android-tools-perms.png" alt="Android permission scanner" width="200">
</p>
<p>
  <img src="docs/screenshots/android-tools-breach.png" alt="Android breach alerts" width="200">
  <img src="docs/screenshots/android-tools-games.png" alt="Android game booster" width="200">
</p>
<p>
  <img src="docs/screenshots/android-fold-tools.png" alt="Galaxy Z Fold unfolded: Tools" width="640">
</p>
<p>
  <img src="docs/screenshots/desktop-tools.png" alt="Windows Tools" width="420">
  <img src="docs/screenshots/desktop-tools-link.png" alt="Windows link checker blocking an unsafe URL" width="420">
</p>
<p>
  <img src="docs/screenshots/desktop-tools-wifi.png" alt="Windows current Wi-Fi info" width="420">
  <img src="docs/screenshots/desktop-tools-breach.png" alt="Windows breach alerts" width="420">
  <img src="docs/screenshots/desktop-tools-boost.png" alt="Windows game booster" width="420">
</p>

From 1.6: the live map, admin controls, DNS and family filters, per-app traffic, achievements and the ping overlay.

<p>
  <img src="docs/screenshots/android-live-map.gif" alt="Android live map: route from you to London" width="420">
</p>
<p>
  <img src="docs/screenshots/android-home-map.png" alt="Android home with the live map and GhostFlix and GhostGames shortcuts" width="200">
  <img src="docs/screenshots/android-admin-devices.png" alt="Android admin: online now, paused and banned devices" width="200">
  <img src="docs/screenshots/android-peer-controls.png" alt="Android: disconnect, ban or remove a device" width="200">
  <img src="docs/screenshots/android-dns-filters.png" alt="Android DNS and family filters" width="200">
</p>
<p>
  <img src="docs/screenshots/android-stats-apps.png" alt="Android data by app" width="200">
  <img src="docs/screenshots/android-schedule.png" alt="Android VPN schedule" width="200">
  <img src="docs/screenshots/android-achievements.png" alt="Android achievements" width="200">
</p>
<p>
  <img src="docs/screenshots/android-fold-home-map.png" alt="Galaxy Z Fold unfolded: home with the live map" width="640">
</p>
<p>
  <img src="docs/screenshots/desktop-home-1.6.png" alt="Windows home with the live map" width="420">
  <img src="docs/screenshots/desktop-admin-1.6.png" alt="Windows admin with online now, disconnect and ban" width="420">
  <img src="docs/screenshots/desktop-dns.png" alt="Windows DNS and family filters" width="420">
  <img src="docs/screenshots/desktop-achievements.png" alt="Windows achievements" width="420">
  <img src="docs/screenshots/desktop-ping-overlay.png" alt="Windows always-on-top ping overlay over a game" width="420">
</p>

The glass navigation: the gradient pill slides to the tab you pick, the icon bounces and the label fades in.

<p>
  <img src="docs/screenshots/android-nav-dock.gif" alt="Android glass dock animation" width="420">
  <img src="docs/screenshots/desktop-rail.gif" alt="Windows glass rail animation" width="120">
</p>

Connect and disconnect: the orb ignites with an ember pulse and a ring sweep, and powers down to standby.

<p>
  <img src="docs/screenshots/desktop-connect.gif" alt="Windows connect animation" width="420">
  <img src="docs/screenshots/android-connect.gif" alt="Android connect animation" width="300">
</p>

Windows: home, standby, usage, invite, admin, settings, locations, split tunnelling, editing a friend, the app lock, and the Ember and Ice themes.

![Windows home](docs/screenshots/desktop-home.png)
![Windows standby](docs/screenshots/desktop-home-off.png)
![Windows usage](docs/screenshots/desktop-stats.png)
![Windows invite](docs/screenshots/desktop-invite.png)
![Windows admin](docs/screenshots/desktop-admin.png)
![Windows settings](docs/screenshots/desktop-settings.png)
![Windows locations](docs/screenshots/desktop-servers.png)
![Windows split tunnelling](docs/screenshots/desktop-split.png)
![Windows edit friend](docs/screenshots/desktop-peer.png)
![Windows app lock](docs/screenshots/desktop-lock.png)
![Windows Ember theme](docs/screenshots/desktop-ember.png)
![Windows Ice theme](docs/screenshots/desktop-ice.png)

Android on a normal phone (412 dp wide):

<p>
  <img src="docs/screenshots/android-home-connected.png" alt="Android home" width="250">
  <img src="docs/screenshots/android-home-standby.png" alt="Android standby" width="250">
  <img src="docs/screenshots/android-stats.png" alt="Android usage" width="250">
</p>
<p>
  <img src="docs/screenshots/android-settings.png" alt="Android settings" width="250">
  <img src="docs/screenshots/android-admin.png" alt="Android admin" width="250">
  <img src="docs/screenshots/android-peer-edit.png" alt="Android edit friend" width="250">
</p>
<p>
  <img src="docs/screenshots/android-servers.png" alt="Android locations" width="250">
  <img src="docs/screenshots/android-split-tunnel.png" alt="Android split tunnelling" width="250">
  <img src="docs/screenshots/android-invite.png" alt="Android invite" width="250">
</p>
<p>
  <img src="docs/screenshots/android-home-ember.png" alt="Android Ember theme" width="250">
  <img src="docs/screenshots/android-home-ice.png" alt="Android Ice theme" width="250">
  <img src="docs/screenshots/android-widget.png" alt="Android home-screen widget" width="250">
</p>

Android on an unfolded Galaxy Z Fold5 (about 830 dp wide): the layout fills the screen and goes two-column.

![Android Fold home](docs/screenshots/android-fold-home-connected.png)
![Android Fold usage](docs/screenshots/android-fold-stats.png)
![Android Fold settings](docs/screenshots/android-fold-settings.png)

## What works how

| Feature | How it works |
| --- | --- |
| Enrol and connect | New devices join with a one-time admin invite (`ghostvpn://` link from `ghostvpn-invite.sh create`). After that, the app connects when you open it. Existing devices keep working when you update — they already have a device key, so they do not need the invite again. WireGuard is built in on Android and bundled on Windows. |
| Live speed, data, session | Real numbers from the tunnel's byte counters. |
| Ads and trackers blocked | AdGuard's blocked count and DNS lookups from the server (`/v1/stats`). AdGuard does not split ads from trackers, so it is one number. |
| Leak check | Asks the GhostVPN API whether the request came through the tunnel, and checks your public IP (two services) is the London server; retries for a few seconds after connecting, then re-checks every 5 minutes. Shows "Checking" until it knows. DNS: an ad domain must resolve to the AdGuard block address. |
| Ping and connection quality | Ping to the server's tunnel address (10.8.0.1), with a TCP fallback when ICMP is filtered. Bars: under 60 ms excellent, 120 good, 220 fair. |
| Auto-reconnect and alerts | If the tunnel stops (service stopped, or no handshake and no ping replies), GhostVPN reconnects with backoff and notifies you when it drops and when it is back. Turn alerts off in Settings. |
| Locations | London with live ping. More cities appear when servers are added to the config (`servers` list). |
| Split tunnelling | Android: pick apps that skip the VPN (WireGuard's excluded applications). Windows: list addresses, ranges or sites that skip the VPN (WireGuard on Windows cannot split by app, so GhostVPN carves them out of AllowedIPs; sites are looked up when you connect). With the kill switch on, excluded traffic is blocked rather than leaked. |
| Profiles and data caps | Each device has a name and avatar. Admins can set a monthly cap per friend; at the cap the server pauses that tunnel until the next month or until the cap is raised. |
| Usage history | Daily and monthly data on each device, stored locally; ads blocked per hour over the last 24 hours from the server. |
| Themes | Violet, Ember and Ice change the accent colours and tint the reaper art. |
| App lock | Android: fingerprint, face or the phone's PIN before Settings and Admin. Windows: a GhostVPN PIN, or Windows Hello where available. |
| One-tap updates | Settings, Updates checks GitHub's latest release. Android downloads the APK and opens the installer; Windows downloads the installer, runs it and closes GhostVPN. |
| Speed test | Downloads 8 MB and uploads 3 MB to the London server through the tunnel. Limited to 8 runs per 10 minutes. |
| Kill switch | Windows: firewall rules that only allow the tunnel. Android: turns on through Android's Always-on VPN and "Block connections without VPN" settings, which the app opens for you. |
| Ghost Mode | Ad blocking plus kill switch plus leak check in one switch. |
| Gaming mode | Smaller packets (MTU 1280) for steadier ping. |
| Smart Wi-Fi | Windows: auto-connect except on Wi-Fi networks you mark as trusted. Android: "Public Wi-Fi" connects when the phone joins Wi-Fi while GhostVPN is running (Android does not let apps read Wi-Fi names without location access). |
| Data alerts | Counted on each device per month, with a notification when you pass your limit. |
| Invite friends | On an admin device the Invite tab creates a one-time invite (single use, expires in 7 days) and shares an `https://` link plus a QR code. The link opens GhostVPN if it is installed, or a download page if not. The first time the app opens it redeems the invite and connects. A pending list shows unused invites, each with Revoke. On other devices the tab shares the download link. The `ghostvpn-invite.sh` command on the server still works too. |
| Admin | Devices marked as admin on the server unlock Admin by themselves: each request is signed with the device's WireGuard key (X25519 with the server's key, then HMAC), so there is nothing to type. Admins can promote another device from Edit. The admin token from the server's credentials file still works as a fallback. Optional `AUTO_ADMIN_NAMES` in the server's `api.env` promotes the first device with a given name once. Kick (they can rejoin) or block (they cannot). |
| Tools | A new Tools tab in the glass footer (Android) and rail (Windows). Nothing in Tools leaves this device except the lookups described below, and only when you run them. |
| QR scanner | Android uses the camera. Windows opens an image of a QR code. The payload is checked like any other link (see Link checker) and only http(s) links can be opened. Links scored as dangerous are blocked. |
| Link checker | Paste or share a link. GhostVPN runs local heuristics (raw IP hosts, plain HTTP sign-in pages, lookalike brand domains, and similar) and, when the network is up, checks the host against the public [OpenPhish](https://openphish.com/) feed (cached for about six hours). Google Safe Browsing and URLhaus are not used — they need API keys. |
| Wi-Fi scanner | Android: this network's security, a warning for open or WEP networks, and nearby SSIDs (location or nearby-Wi-Fi permission). Windows: this PC's current Wi-Fi name and security from Windows, not a list of nearby networks. |
| Permission scanner | Android only: lists installed apps that have been granted sensitive permissions (camera, mic, SMS, location and similar). Optional "include system apps". Windows does not expose the same list; the Tools page says so. |
| Breach alerts | Password check uses Have I Been Pwned's free Pwned Passwords k-anonymity API: only the first five characters of a SHA-1 hash are sent, and the password is not stored. Email check uses the free [XposedOrNot](https://xposedornot.com/) lookup; the address is sent only when you tap Check. Have I Been Pwned's email API is paid, so it is not used. |
| Game booster | Android: launch a game with VPN-optimised (gaming) mode, an optional Do Not Disturb request, and the ping overlay. Windows: switches to the High Performance power plan, turns on gaming mode and the ping overlay; turning it off restores the plan you had before. |
| Widget and tile (Android) | The widget shows status, ping and data and toggles the tunnel. The quick-settings tile toggles the tunnel directly. |

## Install

### Windows

1. Nothing else to install. The installer includes WireGuard's own signed tunnel files, so you do not need the WireGuard app.
2. Download `GhostVPN-Setup-1.7.3.exe` and open it. It is a one-click installer: it replaces any older GhostVPN (one Start Menu entry, one desktop icon), keeps your device keys and enrolment, and opens GhostVPN when it finishes. Windows asks for administrator permission once.
3. Windows SmartScreen will say the publisher is unknown, because the installer is unsigned. Click **More info**, then **Run anyway**.
4. Windows asks for administrator permission once, at install, and each time GhostVPN opens (it needs it to start the tunnel). If this PC is already enrolled, it connects when the app opens. If it is a new device, open the one-time `ghostvpn://` invite an admin sent you after installing.

### Android

1. Download `GhostVPN-1.7.3.apk` in Chrome.
2. If Android asks, allow installs from the browser.
3. Open the APK and install it. If Android says the app conflicts with an existing package, uninstall the older GhostVPN first: GhostVPN 1.4 and later are signed with GhostVPN's own release key, so 1.7.3 installs over 1.6.0, 1.5.0 and 1.4.0, and later updates install over it (Settings, Updates).
4. Open GhostVPN. If this phone is already enrolled, it connects. If it is a new device, open the one-time `ghostvpn://` invite an admin sent you. Android asks for VPN permission once: tap OK. No separate WireGuard app.

### Server

The server is an OVH VPS in London (Ubuntu 26.04, user `ubuntu`). Copy `ghostvpn-server.tar.gz` onto it and run:

```bash
tar -xzf ghostvpn-server.tar.gz
cd server
sudo ./install.sh --host YOUR_OVH_IPV4
```

Passwords are written to `/opt/ghostvpn/secrets/credentials.txt`. Add a friend with:

```bash
sudo /opt/ghostvpn/ghostvpn-invite.sh create "Sam"
```

The rest of this README covers ordering the VPS, what the installer does, and how to build the apps yourself.

## What you need

- An OVHcloud account. The machine this is written for is a **VPS-2** in **London (Erith)**: 4 vCores, 8 GB RAM, **Ubuntu 26.04**, x86_64. The login user OVH creates is `ubuntu`. The public IPv4 is the one OVH assigns. There is no cloud security list.
- Your SSH key, added when you order the VPS.
- For the PC app: nothing. WireGuard's signed tunnel files (wireguard.exe, wg.exe, MIT licensed) are bundled in the installer.
- For the phone: any phone running Android 8 or newer. On a Samsung Galaxy Z Fold, the layout changes when the Fold is opened.

Ubuntu 24.04 and 22.04 still work, including arm64, if you ever move the server. The steps below are the OVH one.

You do not have the VPS address in this repo. Every step that needs it is marked.

## 1. Create the London VPS

1. OVHcloud control panel → VPS → order or reinstall.
2. Location: **London, Erith**.
3. Model: **VPS-2** (4 vCores, 8 GB).
4. Image: **Ubuntu 26.04**.
5. Add your SSH public key. OVH will create the user `ubuntu`.
6. When the VPS is up, copy the public IPv4 from the OVH dashboard. That is the host you pass to the installer.

OVH's Network Firewall is a separate product and is off unless you switch it on. Leave it off. The installer opens the ports on the VPS itself.

`server/cloud-init.yaml` is optional user-data. `GHOSTVPN_REPO` can stay empty. The normal path is the copy in the next step, which does not use git.

## 2. Copy the server onto the VPS and install it

From your own computer, with the bundle `ghostvpn-server.tar.gz`:

```bash
scp ghostvpn-server.tar.gz ubuntu@YOUR_OVH_IPV4:
ssh ubuntu@YOUR_OVH_IPV4
tar -xzf ghostvpn-server.tar.gz
cd server
sudo ./install.sh --host YOUR_OVH_IPV4
```

If you already have this whole project on the VPS, the same command is `sudo ./server/install.sh --host YOUR_OVH_IPV4`. Git is not required either way.

The script sees Ubuntu 26.04 and amd64, installs Docker (Docker's `resolute` repository, or Ubuntu's `docker.io` if that repository is missing), turns on IP forwarding, and opens these ports in ufw and iptables:

| Port | Protocol | Why |
| --- | --- | --- |
| **51820** | UDP | WireGuard |
| **51821** | TCP | Dashboard. You can later limit this in ufw to your home IP. |
| **8443** | TCP | Invite API the apps call |
| **80, 443** | TCP | Optional. One-tap invite links and the download page (see server/INSTALL.txt: Caddy gets a Let's Encrypt certificate for the host name) |
| **22** | TCP | SSH, so the installer does not lock you out |

Do not open port 53 or port 3000. DNS and the AdGuard admin page stay off the public internet.

It then starts five containers:

- **wg-easy** — WireGuard plus the password-protected dashboard, where you add and remove friends and see QR codes.
- **AdGuard Home** — ad and tracker blocking. It shares the WireGuard network, so clients use `10.8.0.1` as DNS and the queries never leave the tunnel until AdGuard talks to Cloudflare and Quad9 over HTTPS.
- **Caddy** — HTTPS for the dashboard (port 51821) and the invite API (port 8443), with a certificate generated on the VM.
- **ghostvpn-api** — redeems an invite code into a WireGuard config by asking wg-easy to create the client.
- **Watchtower** — pulls updated images at 04:15 UTC. Ubuntu itself gets security updates from unattended-upgrades.

When it finishes, read:

```bash
sudo cat /opt/ghostvpn/secrets/credentials.txt
```

That file has the dashboard username and password, the API token, and the certificate fingerprint. The browser will warn that the certificate is self-signed. Compare the fingerprint with the one in that file before you click through.

Dashboard: `https://YOUR_PUBLIC_IP:51821`

AdGuard, from your laptop:

```bash
ssh -L 3000:127.0.0.1:3000 ubuntu@YOUR_OVH_IPV4
```

Then open `http://127.0.0.1:3000`. Same username, the AdGuard password from the credentials file.

wg-easy only reads the public host the first time it creates its database. If the IP changes later, set the new host in the dashboard (Admin → the client endpoint) and run `sudo ./server/install.sh --host NEW_IP` so new invites carry the new address and a new certificate pin. Old invites stop working after the certificate changes, which is what you want.

## 4. Add a friend

Official builds enrol by themselves the first time they open, using the group access code baked in at build time (`GHOSTVPN_GROUP_CODE`, read from your private build config, never committed; the repo has a placeholder). The code allows up to 25 devices by default. To close the door, revoke the group (`ghostvpn-invite.sh group list`) and rebuild with a new code. One-time invites below are an optional extra for people on a build without the code.

On the server:

```bash
sudo /opt/ghostvpn/ghostvpn-invite.sh create "Sam"
```

It prints a short note and a link like `ghostvpn://import?host=…&code=…&pin=…`. Send that in a private chat. One invite works for two devices (phone and laptop) and expires in 30 days. `--uses 1` or `--days 7` if you want it tighter.

They paste the whole link into the app. The pin is how the app knows it is talking to your server and not a lookalike.

To see invites without revealing the codes: `sudo /opt/ghostvpn/ghostvpn-invite.sh list`

To throw an unused code away: `sudo /opt/ghostvpn/ghostvpn-invite.sh revoke ABCD`

If they already connected and you want them gone, delete that device in the dashboard as well. Revoking the code does not close a tunnel that was already created.

You can also add someone by hand in the dashboard and send them the QR or the `.conf` file. The apps import those too.

## 5. Windows app

Download [GhostVPN-Setup-1.7.3.exe](https://github.com/GhostFaceModz/GhostVPN/releases/latest/download/GhostVPN-Setup-1.7.3.exe) from the release. Nothing else needs installing. If this PC is new to GhostVPN, open the admin invite after installing.

Windows will say the publisher is unknown. More info → Run anyway. That goes away only if you later sign the build. The installer is unsigned on purpose, so CI does not need a certificate.

The app has one connect button, a ping, and a traffic counter. Add a tunnel with the invite, a QR image, or a `.conf` file. Settings has two switches:

- **Start when I sign in** opens GhostVPN at login. After you have connected once, the WireGuard tunnel service is set to start with Windows.
- **Kill switch** asks Windows for administrator permission, then blocks outbound traffic that is not the tunnel, the WireGuard program, DHCP, or loopback. If a crash ever leaves the PC offline, open PowerShell as Administrator and run:

```powershell
& "$env:LocalAppData\Programs\GhostVPN\resources\firewall.ps1" -Disable
```

Connect and disconnect call `wireguard.exe /installtunnelservice` and `/uninstalltunnelservice`. The tunnel name is `ghostvpn`.

GitHub Actions also builds the installer on a Windows runner. Open the Actions tab, the latest **CI** run, and the **GhostVPN-windows** artifact if you want a newer unsigned build.

To build it yourself, on a Windows machine:

```bash
cd apps/desktop
npm ci
npm run pack:win
```

`CSC_IDENTITY_AUTO_DISCOVERY=false` skips code signing. On a Mac or Linux machine, `npm test` and `npm run build` typecheck and bundle the UI. The `.exe` comes from the Windows CI job.

## 6. Android app

Download [GhostVPN-1.7.3.apk](https://github.com/GhostFaceModz/GhostVPN/releases/latest/download/GhostVPN-1.7.3.apk), copy it to the phone and open it. Allow install from this source if Android asks. If this phone is new to GhostVPN, open the admin invite after installing.

The phone app is Kotlin and Jetpack Compose. It uses `com.wireguard.android:tunnel` (the official userspace WireGuard library) and `VpnService`. You do not install the WireGuard app separately.

On a Fold, the cover screen is a single column. Open the phone (600dp or wider) and the connect button stays on the left while session stats, settings, or the invite form sit on the right.

The first connect asks Android for VPN permission. That dialog is the system, not GhostVPN.

- **Kill switch** sends you to Android's VPN settings. Turn on Always-on VPN for GhostVPN, then **Block connections without VPN**. While the tunnel is up, a full-tunnel config already keeps other apps from bypassing it. The system switch is what holds traffic when the tunnel is down.
- **Start when I sign in** is reliable once GhostVPN is the always-on VPN. A boot receiver also tries, and Android may ignore it unless that setting is on.

Paste the invite, scan a QR code, or pick a `.conf` file. Tapping a `ghostvpn://` link opens the app.

CI also builds a debug-signed APK. Download the **GhostVPN-android-debug** artifact from the same Actions run if you want a newer build, then copy `app-debug.apk` to the phone or run `adb install app-debug.apk`.

To build it yourself:

```bash
cd apps/android
./gradlew assembleDebug
```

The APK is `app/build/outputs/apk/debug/app-debug.apk`, signed with the debug keystore.

## Day to day

- Connect and disconnect from the app. The button fills mint when the tunnel is up.
- Ping is measured to the WireGuard gateway (`10.8.0.1` for a normal wg-easy network). Traffic numbers come from WireGuard itself.
- DNS for everyone on the tunnel is AdGuard. Ads and common trackers are dropped there.
- Images update themselves. After you change the invite API, copy a new bundle (or `git pull` if you cloned) and run `sudo ./install.sh --host YOUR_OVH_IPV4` again from that folder. Existing passwords are kept. `--rotate` makes new ones and a new certificate, which invalidates old invite pins.

## If something is quiet

- Dashboard or app cannot connect: on the VPS run `sudo ufw status`. It has to allow UDP 51820, TCP 51821, and TCP 8443. If you turned on OVH's Network Firewall, allow the same ports there. An Oracle VM also needs the VCN rules in the optional section below.
- `docker compose ps` in `/opt/ghostvpn` should show the containers up. `docker compose logs wg-easy` is the first place to look.
- WireGuard module: `modprobe wireguard`. Ubuntu's arm64 and amd64 kernels include it. The installer loads it and asks for it on boot.
- Invite fails in the app: the code may be used up or expired. Create a new one. If you regenerated the certificate, old links will not match and should not.
- Phone says the certificate does not match: that is the pin working. Send a fresh invite.

## What still needs your real server

Nothing in the repo contains a live address. You fill these in when the VM exists:

- `sudo ./install.sh --host YOUR_OVH_IPV4` (or a DNS name that points at the VPS)
- `GHOSTVPN_HOST` in `server/cloud-init.yaml`, only if you use user-data. `GHOSTVPN_REPO` stays empty unless you want the VM to clone
- The WireGuard `Endpoint` inside each friend's config. The installer tells wg-easy that host on first boot, and the invite API copies it into the file the app saves.

## Optional: Oracle Cloud instead

The same installer runs on Ubuntu 22.04 or 24.04, arm64 or amd64. Oracle also has a VCN security list in front of the VM. After `install.sh`, open stateful ingress for UDP 51820, TCP 51821, TCP 8443, and TCP 22. The generated file `/opt/ghostvpn/ORACLE-SECURITY-LIST.txt` lists them. Oracle Ubuntu images sometimes REJECT traffic high up in iptables. The installer inserts its allows at the top of INPUT and in DOCKER-USER so those rules still match.

Until that host exists, the apps can still import a `.conf` you create some other way, and the server scripts can be dry-run:

```bash
./server/install.sh --dry-run --host 203.0.113.10 --prefix /tmp/ghostvpn
```

`203.0.113.10` is a documentation address, not a machine.

## How the pieces fit

```
phone or PC
    |  UDP 51820  WireGuard
    |  TCP 8443   invite API (HTTPS, certificate pinned)
    v
Caddy  --->  wg-easy (dashboard on 51821, WireGuard, peer list)
         \->  ghostvpn-api (invite codes)
AdGuard answers DNS on the tunnel address 10.8.0.1
```

The invite API calls wg-easy's HTTP API (`POST /api/client`, then `GET /api/client/{id}/configuration`) with the dashboard username and password. wg-easy 15's API can change between minor releases. The image is pinned to the `15` tag. If a future 15.x moves those paths, the redeem call is the one place to update: `server/api/app.py`.

## Develop

Server tests (shellcheck, unit tests, a dry run), including inside a container:

```bash
bash server/tests/run-tests.sh
docker build -t ghostvpn-server-test -f server/tests/Dockerfile .
docker run --rm -v "$PWD":/work -w /work ghostvpn-server-test
```

Desktop, from `apps/desktop`: `npm ci && npm test && npm run build`.

Android, from `apps/android`: `./gradlew assembleDebug testDebugUnitTest`.

Screen mockups live in `design/`. See `design/README.md`.

WireGuard is a registered trademark of Jason A. Donenfeld. wg-easy, AdGuard Home, and Caddy are used as unmodified container images.
