<p align="center">
  <img src="assets/brand/app-icon-1024.png" alt="GhostVPN" width="192">
</p>

# GhostVPN

A private WireGuard tunnel for you and a few friends. It is not a public VPN service. The server is a small Ubuntu VM you control. The Windows and Android apps are a friendly front door: one big connect button, and they drive the official WireGuard tunnel instead of inventing their own cryptography.

The app connects automatically when you open it. Version 1.3 uses a new obsidian reaper emblem across the icon, tray, splash, and connect orb, with the orb crossfading between connected and standby states.

![Home on Windows](docs/screenshots/desktop-home.png)

## Downloads

Get **v1.3.1** from the [latest release](https://github.com/GhostFaceModz/GhostVPN/releases/latest) page, or use the pinned v1.3.1 links.

- Windows installer: [latest](https://github.com/GhostFaceModz/GhostVPN/releases/latest/download/GhostVPN-Setup-1.3.1.exe) · [v1.3.1](https://github.com/GhostFaceModz/GhostVPN/releases/download/v1.3.1/GhostVPN-Setup-1.3.1.exe)
- Android app: [latest](https://github.com/GhostFaceModz/GhostVPN/releases/latest/download/GhostVPN-1.3.1.apk) · [v1.3.1](https://github.com/GhostFaceModz/GhostVPN/releases/download/v1.3.1/GhostVPN-1.3.1.apk)
- Server bundle: [latest](https://github.com/GhostFaceModz/GhostVPN/releases/latest/download/ghostvpn-server.tar.gz) · [v1.3.1](https://github.com/GhostFaceModz/GhostVPN/releases/download/v1.3.1/ghostvpn-server.tar.gz)

## Screenshots

Home, with Ghost Mode, the live speed graph, leak check, and the speed test on the home screen.

![Windows home](docs/screenshots/desktop-home.png)
![Android home](docs/screenshots/phone-home.png)

Gaming, with low-latency tuning and live regional pings.

![Windows gaming](docs/screenshots/desktop-gaming.png)
![Android gaming](docs/screenshots/phone-gaming.png)

Invite, with a one-tap link and QR code the owner can revoke.

![Windows invite](docs/screenshots/desktop-invite.png)
![Android invite](docs/screenshots/phone-invite.png)

Admin, for people on the tunnel — kick drops them now, block stops them coming back.

![Windows admin](docs/screenshots/desktop-admin.png)
![Android admin](docs/screenshots/phone-admin.png)

Also in this release: usage, settings, about, and the splash with the obsidian reaper emblem.

![Windows usage](docs/screenshots/desktop-usage.png)
![Windows settings](docs/screenshots/desktop-settings.png)
![Windows about](docs/screenshots/desktop-about.png)
![Windows splash](docs/screenshots/desktop-splash.png)
![Android usage](docs/screenshots/phone-usage.png)
![Android settings](docs/screenshots/phone-settings.png)
![Android about](docs/screenshots/phone-about.png)
![Android splash](docs/screenshots/phone-splash.png)

## Install

### Windows

1. Install [WireGuard for Windows](https://www.wireguard.com/install/) first. GhostVPN starts that tunnel. It does not replace it.
2. Download `GhostVPN-Setup-1.3.1.exe` and open it.
3. Windows SmartScreen will say the publisher is unknown, because the installer is unsigned. Click **More info**, then **Run anyway**.
4. The first time, add a tunnel with the invite you were sent if the app has not already enrolled. After that, the app connects automatically when you open it.

### Android

1. Download `GhostVPN-1.3.1.apk` in Chrome.
2. If Android asks, allow installs from the browser.
3. Open the APK and install it. If Android says the app conflicts with an existing package, uninstall the older GhostVPN first: 1.3.1 is signed with GhostVPN's own release key instead of a debug key, and later updates install over it.
4. The first time you connect, Android asks for VPN permission. Allow it, then paste your invite if the app has not already enrolled. After that, the app connects automatically when you open it.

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
- For the PC app: [WireGuard for Windows](https://www.wireguard.com/install/), installed first. GhostVPN starts and stops that tunnel. It does not replace it.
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

Install [WireGuard for Windows](https://www.wireguard.com/install/) first, then download [GhostVPN-Setup-1.3.1.exe](https://github.com/GhostFaceModz/GhostVPN/releases/latest/download/GhostVPN-Setup-1.3.1.exe) from the release.

Windows will say the publisher is unknown. More info → Run anyway. That goes away only if you later sign the build. The installer is unsigned on purpose, so CI does not need a certificate.

The app has one connect button, a ping, and a traffic counter. Add a tunnel with the invite, a QR image, or a `.conf` file. Settings has two switches:

- **Start when I sign in** opens GhostVPN at login. After you have connected once, the WireGuard tunnel service is set to start with Windows.
- **Kill switch** asks Windows for administrator permission, then blocks outbound traffic that is not the tunnel, the WireGuard program, DHCP, or loopback. If a crash ever leaves the PC offline, open PowerShell as Administrator and run:

```powershell
& "$env:LocalAppData\Programs\GhostVPN\resources\firewall.ps1" -Disable
```

Connect and disconnect call `wireguard.exe /installtunnelservice` and `/uninstalltunnelservice`. The tunnel name is `ghostvpn`.

GitHub Actions also builds the installer on a Windows runner. Open the Actions tab, the latest **CI** run, and the **GhostVPN-windows** artifact if you want a newer unsigned build. There is also an `.msi` in that artifact.

To build it yourself, on a Windows machine:

```bash
cd apps/desktop
npm ci
npm run pack:win
```

`CSC_IDENTITY_AUTO_DISCOVERY=false` skips code signing. On a Mac or Linux machine, `npm test` and `npm run build` typecheck and bundle the UI. The `.exe` and `.msi` come from the Windows CI job.

## 6. Android app

Download [GhostVPN-1.3.1.apk](https://github.com/GhostFaceModz/GhostVPN/releases/latest/download/GhostVPN-1.3.1.apk), copy it to the phone and open it. Allow install from this source if Android asks.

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
