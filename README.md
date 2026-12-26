<div align="center">

<img src="docs/images/banner.jpg" alt="Oryvex DriveTunnel Banner" width="100%" />

<br />
<br />

<img src="docs/images/logo.png" alt="Oryvex DriveTunnel Icon" width="88" height="88" />

<h1>Oryvex DriveTunnel</h1>

<p>
  <strong>End-to-End Encrypted Internet Tunnel over Google Drive</strong><br />
  100% Native Go Desktop GUI · Android &amp; iOS Clients · Built-In Cloud Web Setup Panel
</p>

<p>
  <img src="https://img.shields.io/badge/Go-1.26+-00ADD8?style=flat-square&logo=go&logoColor=white" alt="Go 1.26+" />
  <img src="https://img.shields.io/badge/Desktop_GUI-Fyne_v2.8.5-0EA5E9?style=flat-square&logo=go&logoColor=white" alt="Fyne v2.8.5" />
  <img src="https://img.shields.io/badge/Cloud_Deploy-Railway_%7C_Render_%7C_Fly.io_%7C_Docker_%7C_K8s_%7C_VPS-10B981?style=flat-square&logo=docker&logoColor=white" alt="Universal Deploy" />
  <img src="https://img.shields.io/badge/Clients-Windows_%7C_Linux_%7C_macOS_%7C_Android_%7C_iOS-1E293B?style=flat-square" alt="Multi-Platform" />
  <img src="https://img.shields.io/badge/Created_by-Muvixo-0F172A?style=flat-square" alt="Created by Muvixo" />
</p>

<p>
  <a href="#-method-1-built-in-cloud-web-setup-panel-recommended"><strong>🚀 Cloud Web Panel</strong></a> ·
  <a href="#-client-installation--setup"><strong>💻 Clients</strong></a> ·
  <a href="#-cli-command-reference"><strong>⌨️ CLI Reference</strong></a> ·
  <a href="docs/personal-google-setup.md"><strong>🔑 Google OAuth Guide</strong></a> ·
  <a href="docs/architecture.md"><strong>📐 Architecture</strong></a>
</p>

</div>

---

<div align="center">

| 🔒 Zero Direct Server IP | 🌐 Cloud Web Setup Panel | 🖥️ 100% Native Go Desktop | ⚡ TCP + UDP + Exit DNS |
| :---: | :---: | :---: | :---: |

</div>

---

## 📑 Table of Contents

1. [How It Works](#-how-it-works)
2. [Platform Support & Quick Decision Guide](#-platform-support--quick-decision-guide)
3. [Capacity, Speed & Google Drive Quotas](#-capacity-speed--google-drive-quotas)
4. [Step 0 (One-Time): Google Cloud OAuth Setup](#-step-0-one-time-google-cloud-oauth-setup)
5. [Method 1: Built-In Cloud Web Setup Panel (Recommended)](#-method-1-built-in-cloud-web-setup-panel-recommended)
   - [Railway (Zero CLI Required)](#railway-zero-cli-required)
   - [Render](#render)
   - [Fly.io](#flyio)
   - [Docker & Docker Compose](#docker--docker-compose)
   - [VPS or Local Machine](#vps-or-local-machine)
6. [Method 2: Headless Deployments (VPS `systemd`, Docker, Kubernetes)](#-method-2-headless-deployments-vps-systemd-docker-kubernetes)
7. [Client Installation & Setup](#-client-installation--setup)
8. [Environment Variables Reference](#-environment-variables-reference)
9. [CLI Command Reference](#-cli-command-reference)
10. [Security Model](#-security-model)
11. [Troubleshooting & FAQ](#-troubleshooting--faq)
12. [Building & Testing from Source](#-building--testing-from-source)

---

## 🧭 How It Works

**Oryvex DriveTunnel** relays end-to-end encrypted traffic between your **Client** and your **Exit** server through a private **Google Drive** mailbox:

```text
┌──────────────────────────────────────────────────────────┐
│  Client: Windows · Linux · macOS · Android · iOS · CLI   │
└───────────────────────────┬──────────────────────────────┘
                            │  Encrypted TCP / UDP via Google Drive API
                            ▼
                 ┌────────────────────┐
                 │    Google Drive    │  ◄── No direct connection to Exit IP
                 └──────────┬─────────┘
                            │  Automatic runtime cleanup (mailbox janitor)
                            ▼
┌──────────────────────────────────────────────────────────┐
│  Exit: Railway · Render · Fly.io · Docker · K8s · VPS    │
└───────────────────────────┬──────────────────────────────┘
                            │  Direct Internet (or optional WARP/SOCKS5 proxy)
                            ▼
                    [ Open Internet ]
```

---

## 🗺️ Platform Support & Quick Decision Guide

| Target | Mode | Config Included | Best For |
| :--- | :--- | :--- | :--- |
| **Railway** | Auto Web Panel (`$PORT`, `/healthz`) | `railway.json` + `Dockerfile` | Fastest zero-terminal cloud setup |
| **Render** | Auto Web Panel (`$PORT`, `/healthz`) | `render.yaml` + `Dockerfile` | One-click Blueprint web deploy |
| **Fly.io** | Auto Web Panel (`:8080`, `/healthz`) | `fly.toml` + `Dockerfile` | Global edge regions (Frankfurt, Amsterdam, etc.) |
| **Docker / Compose** | Web Panel or Headless | `Dockerfile` + `docker-compose.yml` | Self-hosted servers with persistent `/data` volume |
| **Linux VPS (`systemd`)** | Web Panel or Headless | `deploy/systemd/oryvexdt-exit.service` | Heavy monthly bandwidth (1–20 TB+) & lowest cost |
| **Kubernetes / ECS / Koyeb** | Headless or Web Panel | `deploy/kubernetes/deployment.yaml` | Cluster & container-orchestrated environments |
| **Windows / Linux / macOS** | Native Go Desktop GUI (`Fyne v2.8.5`) | Inno Setup `.exe` + Portable `.zip` | Everyday desktop proxy, System Proxy & LAN sharing |
| **Android & iOS** | Native Mobile Apps | APK / iOS client | On-the-go mobile VPN with Per-App & Quota controls |

---

## 📊 Capacity, Speed & Google Drive Quotas

Temporary tunnel objects are deleted automatically during runtime, so the **15 GB Google Drive storage limit is rarely the bottleneck**. Real-world capacity depends on two things:

### 1. Google Drive API Rate Limits
- **Personal / Household (1–4 devices):** Suitable for 24/7 everyday browsing, messaging, and standard streaming.
- **Measured project benchmarks (`docs/install.md`):**
  - **8 concurrent clients** (sixteen 16 MiB transfers + 2 active calls): **73.33 Mb/s** combined throughput.
  - **120 users behind a shared gateway** (1 MiB upload + 1 MiB download + HTTPS each): all completed (concurrent live calls did not connect under that load).
- **Rate-limit behavior:** If too many devices poll one Google account simultaneously or run heavy continuous downloads, your account is **not** banned — the client detects the rate limit, backs off automatically, and resumes after cooldown.

### 2. Exit Host Bandwidth
- **VPS:** Limited only by your VPS monthly transfer (typically 1–20 TB/month) — best choice for heavy usage.
- **Railway / Render / Fly.io (Free / Hobby):** Bounded by monthly platform credits and egress allowances.

> [!TIP]
> **Maximize Quota & Uptime**
> - Always **Publish** your Google OAuth app (unpublished `Testing` apps expire refresh tokens every 7 days).
> - For web & messaging only, disable UDP (`--udp=false` or uncheck **Enable UDP** in the Web Panel).
> - Turn on **Conserve Idle UDP** (`--conserve-idle-udp`) for always-on devices.
> - Split larger groups across separate Google accounts / Cloud projects.

---

## 🔑 Step 0 (One-Time): Google Cloud OAuth Setup

Create your own free Google OAuth Desktop client once (~3 minutes, no billing card required):

1. Open [Google Cloud Console](https://console.cloud.google.com/) and create a project (e.g., `oryvex-tunnel`).
2. Go to **APIs & Services → Library**, search **Google Drive API**, and click **Enable**.
3. Go to **APIs & Services → OAuth consent screen** (or **Google Auth Platform → Branding / Audience**):
   - Select **External**, enter an app name and your email, and save.
   - Open **Audience** and click **Publish App** so status switches from `Testing` to `In production`.
4. Go to **APIs & Services → Credentials → Create Credentials → OAuth client ID**:
   - Application type: **Desktop app**.
   - Click **Create** and copy **Client ID** and **Client Secret** (or download `oauth-client.json`).

> [!IMPORTANT]
> Do **not** skip **Publish App** in Step 3. Leaving your OAuth app in `Testing` causes Google to expire refresh tokens every 7 days. Illustrated screenshots are in [`docs/personal-google-setup.md`](docs/personal-google-setup.md).

---

## 🚀 Method 1: Built-In Cloud Web Setup Panel (Recommended)


### Railway (Zero CLI Required)

1. Go to [Railway](https://railway.app/) → **New Project → Deploy from GitHub Repo** → select `OryvexDriveTunnel`. (`railway.json` and `Dockerfile` are detected automatically.)
2. Open **Variables** and add:
   - `ORYVEXDT_PANEL_PASSWORD` = a strong password of your choice. *(If omitted, a random 24-character password is generated and printed in Deploy Logs.)*
3. Open **Settings → Networking → Public Networking** → click **Generate Domain** (port `8080` is detected automatically).
4. Open `https://xxxx.up.railway.app` in your browser and sign in.
5. Open the **Web Setup Wizard (Google OAuth)** tab:
   - Paste **Google Client ID** and **Client Secret** (or paste `oauth-client.json`).
   - Click **1. Generate Google Login Link** → click **Open Google Approval** → click **Allow**.
   - Your browser redirects to `http://127.0.0.1:1/?state=...&code=...` and shows *"This site can't be reached"* — **this is expected!**
   - Copy the **full URL from your browser address bar**, paste it into Step 2 in the panel, and click **2. Complete Setup & Start Exit**.
6. Go to **Dashboard & Export**:
   - Copy or download **`client.oryvexdt`** to import into your Desktop / Mobile clients.
   - **Save for redeploys:** Copy **`ORYVEXDT_EXIT_B64`** and save it in Railway **Variables** (or mount a Railway Volume at `/data`) so your Exit config auto-loads after every redeploy!

### Render

`render.yaml` is preconfigured (`type: web`, `/healthz`, Web Panel enabled):
1. In [Render](https://render.com/), select **New → Blueprint** and connect your repo.
2. Set `ORYVEXDT_PANEL_PASSWORD` and deploy.
3. Open `https://<service>.onrender.com`, complete the Wizard, and copy `ORYVEXDT_EXIT_B64` into Render **Environment**.

### Fly.io

`fly.toml` is preconfigured with port `8080` and `/healthz`:
```bash
fly launch --no-deploy
fly secrets set ORYVEXDT_PANEL_PASSWORD="YourStrongPassword"
fly deploy
```
Open `https://<your-app>.fly.dev`, finish the Wizard, then persist config:
```bash
fly secrets set ORYVEXDT_EXIT_B64="PASTE_BASE64_FROM_PANEL"
```

### Docker & Docker Compose

```bash
ORYVEXDT_PANEL_PASSWORD="YourStrongPassword" docker compose up -d --build
```
Or with `docker run`:
```bash
docker build -t oryvexdt-exit .
docker run -d --name oryvexdt-exit --restart unless-stopped \
  -p 8080:8080 \
  -v "$(pwd)/oryvexdt-kit:/data" \
  -e ORYVEXDT_WEB_PANEL=true \
  -e ORYVEXDT_PANEL_PASSWORD="YourStrongPassword" \
  oryvexdt-exit
```
Open `http://SERVER_IP:8080` in your browser.

### VPS or Local Machine

```bash
oryvexdt web-panel \
  --listen 0.0.0.0:8080 \
  --data-dir ./oryvexdt-kit \
  --password "YourStrongPassword"
```

---

## ⚙️ Method 2: Headless Deployments (VPS `systemd`, Docker, Kubernetes)

<details>
<summary><strong>Click to expand Headless CLI, VPS systemd, Docker, Kubernetes & WARP Exit Proxy guides</strong></summary>

### Linux VPS (`systemd`)
```bash
oryvexdt setup init --out ./oryvexdt-kit
sudo oryvexdt service install --config "$(pwd)/oryvexdt-kit/exit.json" --name oryvexdt-exit
sudo systemctl status oryvexdt-exit
```
*(Reference unit file: `deploy/systemd/oryvexdt-exit.service`.)*

### Encode `exit.json` to Single-Line Base64
```bash
sh deploy/scripts/encode_exit_b64.sh ./oryvexdt-kit/exit.json
```

### Headless Docker (Zero Open Ports)
```bash
docker run -d --name oryvexdt-exit --restart unless-stopped \
  -e ORYVEXDT_WEB_PANEL=false \
  -e ORYVEXDT_EXIT_B64="$(sh deploy/scripts/encode_exit_b64.sh ./oryvexdt-kit/exit.json)" \
  oryvexdt-exit
```

### Kubernetes
```bash
kubectl create secret generic oryvexdt-exit-secret \
  --from-file=exit.json=./oryvexdt-kit/exit.json
kubectl apply -f deploy/kubernetes/deployment.yaml
```

### Optional Upstream Exit Proxy (e.g., Cloudflare WARP)
Set `ORYVEXDT_EXIT_PROXY=socks5h://127.0.0.1:40000` in any deployment mode above.

</details>

---

## 💻 Client Installation & Setup

| Platform | Package / Method | Highlights |
| :--- | :--- | :--- |
| **Windows (x64)** | `OryvexDriveTunnel_windows_x64_setup.exe` (Inno Setup) or `OryvexDriveTunnel_windows_x64_portable.zip` | Native Go GUI (`Fyne v2.8.5`), embedded IBM Plex Sans & JetBrains Mono, Proxy & System Proxy modes, authenticated LAN SOCKS sharing |
| **Linux / macOS** | Native Go desktop release or `oryvexdt serve-client --config ./client.oryvexdt` | Same native Go GUI or lightweight CLI SOCKS5 proxy on `127.0.0.1:18080` |
| **Android** | APK from [GitHub Releases](https://github.com/Muvixo/OryvexDriveTunnel/releases) | `EncryptedSharedPreferences` storage, Per-App VPN split tunneling, live Drive rate-limit indicator |
| **iOS** | iOS client + `client.oryvexdt` | Memory-tuned Go engine, built-in **Lower Drive usage** toggle |

**Quick connect on Desktop:**
1. Open **Import Profile** and load or paste `client.oryvexdt`.
2. In **Connection**, select **Proxy (SOCKS5 & HTTP)** or **System Proxy**, choose **Google Front (Pinned)** on restricted networks, and click **Connect**.

---

## 🔧 Environment Variables Reference

| Variable | Purpose | Default / Example |
| :--- | :--- | :--- |
| `ORYVEXDT_WEB_PANEL` | Enable/disable Cloud Web Setup Panel | Auto `true` on Railway/Render/Fly; `false` in plain Docker (`true` in `docker-compose.yml`) |
| `ORYVEXDT_PANEL_PASSWORD` | Web Panel login password | Auto-generated & logged on startup if unset |
| `PORT` | HTTP listen port for Web Panel | `8080` (auto-injected by Railway / Render) |
| `ORYVEXDT_DATA_DIR` | Data directory for `exit.json` & client profiles | `/data` (or `./oryvexdt-panel-data`) |
| `ORYVEXDT_EXIT_B64` | Single-line Base64-encoded `exit.json` | Copied from Web Panel or `encode_exit_b64.sh` |
| `ORYVEXDT_EXIT_JSON` | Raw `exit.json` JSON string | `{"secret":...}` |
| `ORYVEXDT_CONFIG` | Mounted `exit.json` file path | `/data/exit.json` |
| `ORYVEXDT_EXIT_FILE` | Alternate secret file path (e.g., K8s Secret) | `/secrets/exit.json` |
| `ORYVEXDT_EXIT_PROXY` | Optional outbound proxy for Exit traffic | `socks5h://127.0.0.1:40000` |
| `ORYVEXDT_EXTRA_ARGS` | Extra CLI flags for headless `serve-exit` | `--observe` |

---

## ⌨️ CLI Command Reference

| Command | Description |
| :--- | :--- |
| `oryvexdt web-panel [--listen :8080] [--data-dir /data]` | Launch the built-in Cloud Web Setup Panel & live Exit manager |
| `oryvexdt setup init --out ./oryvexdt-kit` | Interactive CLI wizard to create a new Drive mailbox, `exit.json`, and `client.oryvexdt` |
| `oryvexdt setup renew-oauth --kit ./oryvexdt-kit` | Refresh Google OAuth credentials in an existing kit |
| `oryvexdt serve-exit --config ./exit.json` | Run the Exit node headlessly |
| `oryvexdt serve-client --config ./client.oryvexdt --listen 127.0.0.1:18080` | Run the local SOCKS5 client proxy |
| `oryvexdt service install --config ./exit.json` | Install and enable a Linux `systemd` background Exit service |
| `oryvexdt probe-exit --config ./client.oryvexdt --socks 127.0.0.1:18080` | Measure end-to-end tunnel reachability & round-trip latency |
| `oryvexdt cleanup --config ./exit.json --older-than 2h --delete` | Manually purge old temporary objects from the Drive mailbox |
| `oryvexdt repair-mailbox --kit ./oryvexdt-kit` | Recreate a missing Drive mailbox folder without rebuilding clients from scratch |
| `oryvexdt revoke --config ./exit.json --revoke-oauth` | Revoke Google OAuth tokens and disable a kit |

---

## 🔒 Security Model

- **Treat configs like passwords:** `exit.json`, `client.json`, and `client.oryvexdt` contain your Google OAuth refresh token and tunnel secret — never commit or share them publicly.
- **Hardened container:** Runs as non-root `UID 10001`, `0600` runtime secret files, and `no-new-privileges`.
- **Hardened Web Panel:** Constant-time password check, `HMAC-SHA256` signed `HttpOnly; SameSite=Strict` cookies, and automatic secret redaction in live logs.
- **Authenticated LAN sharing:** Desktop LAN SOCKS requires a minimum 8-character password.
- **Instant revocation:** Run `oryvexdt revoke --config exit.json --revoke-oauth` or remove the app in Google Account Security.

---

## 🛟 Troubleshooting & FAQ

- **Connection breaks after 7 days:** Your Google OAuth app is still in `Testing` mode. Click **Publish App** in Google Cloud **Audience**, then re-authorize via the Web Panel or `oryvexdt setup renew-oauth`.
- **Browser shows "This site can't be reached" on `127.0.0.1:1` in Step 2:** That is expected. Copy the full address-bar URL (`http://127.0.0.1:1/?state=...&code=...`) and paste it into Step 2 of the Web Panel.
- **Railway resets to "Not Configured" after redeploy:** Save `ORYVEXDT_EXIT_B64` from the panel into Railway **Variables** (or attach a Volume at `/data`).
- **`Google Drive is limiting requests`:** Leave the client connected while automatic backoff completes, reduce concurrent devices per account, or enable `Conserve Idle UDP` / TCP-only mode.

---

## 🛠️ Building & Testing from Source

```bash
# Build CLI, Exit server, and Cloud Web Panel
go build -o oryvexdt ./cmd/oryvexdt

# Run all Go core, CLI, and Web Panel tests
go vet ./...
go test -v ./internal/oryvexdt ./cmd/oryvexdt ./clients/ios/engine/...

# Run universal deploy kit tests (entrypoint, Base64, permissions, Web Panel mode)
sh deploy/test_deploy_kit.sh

# Build and test native Go Desktop GUI (Go 1.26+ and OpenGL/Wayland dev libs on Linux)
go -C clients/desktop vet ./...
go -C clients/desktop test -v ./...
go -C clients/desktop build -o OryvexDriveTunnel .
```

---

<div align="center">
  <sub>Built with Go &amp; Fyne · Created by <strong>Muvixo</strong> · <a href="https://github.com/Muvixo/OryvexDriveTunnel">github.com/Muvixo/OryvexDriveTunnel</a></sub>
</div>
