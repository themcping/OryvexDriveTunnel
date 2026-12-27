# Oryvex DriveTunnel Desktop (Native Go GUI)

**Created by Muvixo**

A 100% native Go desktop application built with [Fyne v2](https://fyne.io/) — zero HTML, CSS, JavaScript, WebView, or Electron overhead.

## Highlights
- **Pure Go GUI:** Native rendering on Linux and Windows with a flat, solid-color Dark & Light theme (zero gradients).
- **5 Dedicated Views:** Connection Console, Saved Profiles, Profile Import (`.oryvexdt` / `.json` file or paste), Runtime & Performance Settings, and Live Redacted Logs.
- **Security Preserved:** Private `0700`/`0600` profile storage, authenticated LAN sharing (`>= 8`-character password required), automatic OAuth/profile secret redaction in logs, and automatic system proxy cleanup on disconnect/exit.
- **Synced Tag Versioning:** Build version syncs automatically from `VERSION` and `-ldflags "-X main.version=vX.Y.Z"`.

## Build & Test

### Linux Prerequisites
```bash
sudo apt-get install -y libgl1-mesa-dev xorg-dev
```

### Run Headless Tests & Build
```bash
cd clients/desktop
go vet ./...
go test -v ./...
go build -trimpath -ldflags "-s -w -X main.version=v1.0.0" -o oryvexdt-desktop .
```

### Windows Build (MinGW64 `gcc` + `CGO_ENABLED=1`)
```bash
cd clients/desktop
CGO_ENABLED=1 go build -trimpath -ldflags "-H=windowsgui -s -w -X main.version=v1.0.0" -o oryvexdt-desktop.exe .
```
