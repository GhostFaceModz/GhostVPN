# GhostVPN

A private WireGuard tunnel for you and a few friends. It is not a public VPN service. The server is a small Ubuntu VM you control. The Windows and Android apps are a friendly front door: one big connect button, and they drive the official WireGuard tunnel instead of inventing their own cryptography.

![Connected on the desktop](design/mockups/png/desktop-connected.png)

The look matches the rest of the Ghost family: dark, quiet, a mint glow when the tunnel is up.

## What you need

- An Oracle Cloud account, with the Always Free Ampere quota available in **UK South (London)**, region `uk-london-1`.
- An SSH key.
- For the PC app: [WireGuard for Windows](https://www.wireguard.com/install/), installed first. GhostVPN starts and stops that tunnel. It does not replace it.
- For the phone: a Samsung Galaxy Z Fold5, or any phone running Android 8 or newer. The layout changes when the Fold is opened.

You do not have a server IP yet. Every step that needs one is marked. Nothing here is hardcoded to a machine.

## 1. Create the London VM

1. In the Oracle console, set the region to **UK South (London)**.
2. Compute → Instances → Create instance.
3. Image: **Ubuntu 24.04** (22.04 is fine too). Pick the **aarch64** build if you are using Ampere.
4. Shape: **VM.Standard.A1.Flex** (Ampere). 1 OCPU and 6 GB of memory is enough. The same install works on an x86 shape if that is all you have.
5. Networking: give it a public IPv4 address. Then go to Networking → IP Management → Reserved public IPs and reserve that address, so a reboot does not change it.
6. Add your SSH public key.
7. Create the instance and copy the public IP. That is the host you will pass to the installer.

You can paste `server/cloud-init.yaml` as the instance user-data if the git repo is reachable from the VM. Replace `GHOSTVPN_HOST` and `GHOSTVPN_REPO` first. If the repo is private, skip cloud-init and do the SSH steps below instead.

## 2. Open Oracle's firewall

Oracle has a second firewall in front of the VM, the VCN security list. The installer opens the ports on Ubuntu. You still have to open them here, or the packets never arrive.

Networking → Virtual cloud networks → your VCN → Security Lists → the list on this subnet → Add Ingress Rules. Leave them stateful.

| Source | Protocol | Port | Why |
| --- | --- | --- | --- |
| `0.0.0.0/0` | UDP | **51820** | WireGuard |
| `0.0.0.0/0` | TCP | **51821** | Dashboard. Narrow this to your home IP if you can. |
| `0.0.0.0/0` | TCP | **8443** | Invite API the apps call |
| `0.0.0.0/0` | TCP | **22** | SSH. Narrow this too. |

Do not open port 53 or port 3000. DNS and the AdGuard admin page stay off the public internet.

If the VM has a public IPv6 address, add the same rules for `::/0`.

## 3. Install the server

SSH in, clone this repo, and run the installer with the public IP (or a DNS name that points at it):

```bash
git clone YOUR_GIT_URL
cd YOUR_REPO
sudo ./server/install.sh --host YOUR_PUBLIC_IP
```

The script detects arm64 or amd64, installs Docker, turns on IP forwarding, opens the ports in ufw and iptables (including the rules Oracle images bury under a REJECT), and starts five containers:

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
ssh -L 3000:127.0.0.1:3000 ubuntu@YOUR_PUBLIC_IP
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

Install [WireGuard for Windows](https://www.wireguard.com/install/) first.

The installer is built by GitHub Actions on a Windows runner (unsigned, on purpose, so CI does not need a certificate):

1. Open the Actions tab for this repo and the latest **CI** run.
2. Download the **GhostVPN-windows** artifact.
3. Run `GhostVPN-Setup-1.0.0.exe` (there is also an `.msi`).

Windows will say the publisher is unknown. More info → Run anyway. That goes away only if you later sign the build.

The app has one connect button, a ping, and a traffic counter. Add a tunnel with the invite, a QR image, or a `.conf` file. Settings has two switches:

- **Start when I sign in** opens GhostVPN at login. After you have connected once, the WireGuard tunnel service is set to start with Windows.
- **Kill switch** asks Windows for administrator permission, then blocks outbound traffic that is not the tunnel, the WireGuard program, DHCP, or loopback. If a crash ever leaves the PC offline, open PowerShell as Administrator and run:

```powershell
& "$env:LocalAppData\Programs\GhostVPN\resources\firewall.ps1" -Disable
```

Connect and disconnect call `wireguard.exe /installtunnelservice` and `/uninstalltunnelservice`. The tunnel name is `ghostvpn`.

To build it yourself, on a Windows machine:

```bash
cd apps/desktop
npm ci
npm run pack:win
```

`CSC_IDENTITY_AUTO_DISCOVERY=false` skips code signing. On a Mac or Linux machine, `npm test` and `npm run build` typecheck and bundle the UI. The `.exe` and `.msi` come from the Windows CI job.

## 6. Android app

The phone app is Kotlin and Jetpack Compose. It uses `com.wireguard.android:tunnel` (the official userspace WireGuard library) and `VpnService`. You do not install the WireGuard app separately.

On a Fold, the cover screen is a single column. Open the phone (600dp or wider) and the connect button stays on the left while session stats, settings, or the invite form sit on the right.

CI builds a debug-signed APK:

1. Download the **GhostVPN-android-debug** artifact from the same Actions run.
2. Copy `app-debug.apk` to the phone and open it, or `adb install app-debug.apk`.
3. Allow install from this source if Android asks.

The first connect asks Android for VPN permission. That dialog is the system, not GhostVPN.

- **Kill switch** sends you to Android's VPN settings. Turn on Always-on VPN for GhostVPN, then **Block connections without VPN**. While the tunnel is up, a full-tunnel config already keeps other apps from bypassing it. The system switch is what holds traffic when the tunnel is down.
- **Start when I sign in** is reliable once GhostVPN is the always-on VPN. A boot receiver also tries, and Android may ignore it unless that setting is on.

Paste the invite, scan a QR code, or pick a `.conf` file. Tapping a `ghostvpn://` link opens the app.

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
- Images update themselves. After you change this repo's API, SSH in, `git pull`, and run `sudo ./server/install.sh --host YOUR_PUBLIC_IP` again. Existing passwords are kept. `--rotate` makes new ones and a new certificate, which invalidates old invite pins.

## If something is quiet

- Dashboard or app cannot connect: check the VCN security list and `sudo ufw status` on the VM. Both have to allow UDP 51820, TCP 51821, and TCP 8443.
- `docker compose ps` in `/opt/ghostvpn` should show the containers up. `docker compose logs wg-easy` is the first place to look.
- WireGuard module: `modprobe wireguard`. Ubuntu's arm64 and amd64 kernels include it. The installer loads it and asks for it on boot.
- Invite fails in the app: the code may be used up or expired. Create a new one. If you regenerated the certificate, old links will not match and should not.
- Phone says the certificate does not match: that is the pin working. Send a fresh invite.

## What still needs your real server

Nothing in the repo contains a live address. You fill these in when the VM exists:

- `sudo ./server/install.sh --host YOUR_PUBLIC_IP` (or a DNS name)
- `GHOSTVPN_HOST` and `GHOSTVPN_REPO` in `server/cloud-init.yaml`, if you use user-data
- The WireGuard `Endpoint` inside each friend's config. The installer tells wg-easy that host on first boot, and the invite API copies it into the file the app saves.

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
