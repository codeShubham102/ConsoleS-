# ConsoleS

**PlayStation-Inspired Android Living-Room Game Console Hub** — *Made by [CodeShubham102](https://github.com/codeShubham102)*

ConsoleS turns your Android phone, tablet, or TV box into a sleek PS4-style living-room console hub with a 60fps XMB home ribbon, OLED Dark Mode (default), zero-asset procedural console audio, built-in retro mini-games, USB OTG ROM scanning, Potato Mode low-end optimization, Smart TV mirroring, and native **S!pad** wireless & Dual-Screen gamepad support.

## Download APK

Grab the latest ready-to-install APK directly from **[GitHub Releases](../../releases/latest)** — no build tools or GitHub login required.

---

## Features

- **XMB Living-Room Interface & OLED Dark Mode**
  - Landscape console navigation with adaptive tablet support, smooth 60fps Flow Wave animated background (4 selectable color themes), and deep **OLED Dark Mode** enabled by default.
  - 3-stage cinematic boot sequence with zero-asset 16-bit PCM procedural sound effects (`AudioTrack`).
- **Single-Phone TV Console Mode (Dual-Screen Gamepad)**
  - Connect your phone/tablet to a TV via HDMI, USB-C DisplayPort, or Smart View/Miracast.
  - Enable **Settings → TV & Controller → Dual-Screen TV Mode (Auto-Launch S!pad)** to open games full-screen on the TV display while automatically launching **S!pad** (`com.shubhamkumar.spad`) on your phone screen as a low-latency localhost (`127.0.0.1:9090`) wireless controller.
- **Zero-Config S!pad Controller Hub**
  - Automatic LAN discovery via mDNS (`_consoles._tcp.`) and SSDP (`239.255.255.250:1900`), plus UDP (`0.0.0.0:9090`, including `127.0.0.1` loopback) and RFC 6455 WebSocket (`0.0.0.0:8765`).
  - Scannable QR pairing sheet, P1–P4 DualShock light-bar player slots, hardware Bluetooth/USB gamepad support, customizable virtual DualShock 4 touch overlay, and an optional Android Accessibility Input Bridge (`ConsoleSInputService`).
- **Unified Game Library & USB OTG ROM Scanner**
  - Mount any USB OTG drive or local folder via Android SAF (`DocumentsContract`) to scan PS1, PS2, PSP, and PS3 ROMs/ISOs into a local Room database cache.
  - Direct Intent launcher for popular Android emulators (DuckStation, NetherSX2/AetherSX2, PPSSPP, RetroArch, Vita3K, RPCSX/aPS3e) and Wi-Fi streaming apps (Chiaki, PS Remote Play, Moonlight).
  - Includes 2 built-in 60fps Canvas mini-games (**Space Retro Shooter** and **Neon Pong**) ready to play offline with zero setup.
- **Potato Mode & Hardware Auto-Profiler**
  - Automatically profiles device SoC, RAM, Vulkan version, and performance tier (**Tier S / A / B**) with per-game compatibility badges.
  - One-tap **Potato Mode** freezes background animations/SFX, requests sustained performance mode, triggers memory cleanup, and exports low-resolution performance configs for emulators.
- **Smart TV Mirroring (Port 8080)**
  - Built-in `MediaProjection` foreground service streams your screen over local Wi-Fi (`http://<device-ip>:8080`) for any Smart TV browser, paired with a quick shortcut to Android Cast / Wireless Display settings.

---

## Plug-and-Play Quick Start

| Mode | Ready Out of the Box? | What You Need |
| --- | --- | --- |
| Built-in Mini-Games, XMB UI, Virtual DualShock, Hardware Bluetooth/USB Controllers | **Yes** | Install the APK and play immediately |
| Smart TV Mirroring (Port 8080) | **Yes** | Same Wi-Fi network + any Smart TV browser |
| PS1 / PS2 / PSP / PS3 ROM Library | Optional setup | Mount a ROM folder / USB OTG drive + install your preferred emulator(s) |
| Remote Wi-Fi / Dual-Screen S!pad Gamepad | Optional setup | Install companion app **S!pad** (`com.shubhamkumar.spad`) |

---

## Tech Stack

- **Language & UI:** Kotlin, Jetpack Compose, Material 3
- **Architecture:** Single-Activity MVVM (`ViewModel` + `StateFlow`)
- **Persistence:** Room Database (ROM library cache) & Jetpack DataStore Preferences
- **SDK Targets:** `minSdk 24` (Android 7.0) · `compileSdk 36.1` · `targetSdk 36`
- **Build System:** Gradle 9.3.1 (Kotlin DSL), AGP 9.1.1, Java 21

---

## Building Locally

### Prerequisites
- **JDK 21** (Eclipse Temurin recommended)
- **Android SDK** with Platform 36 (`android-36.1`)

### Commands

1. Restore the debug keystore (if building from a fresh clone):
   ```bash
   base64 -d debug.keystore.base64 > debug.keystore
   ```
2. Run unit & Robolectric tests:
   ```bash
   ./gradlew :app:testDebugUnitTest
   ```
3. Build the Debug APK:
   ```bash
   ./gradlew :app:assembleDebug
   ```
   The compiled APK will be located at:
   `app/build/outputs/apk/debug/app-debug.apk`

---

## Automated APK Builds & GitHub Releases

This repository includes a GitHub Actions workflow at `.github/workflows/build-apk.yml` that automatically runs tests, builds the APK, and publishes it directly to **GitHub Releases** on:
- Every push to `main` / `master` or manual trigger (**Actions → Build Android APK → Run workflow**) — automatically updates the **`ConsoleS Latest APK`** release with direct APK downloads (`ConsoleS-debug.apk`, plus `ConsoleS-release.apk` if signing secrets are set)
- Every version tag push (`v*`, e.g., `v1.0.0`) — publishes a permanent versioned GitHub Release with release notes and attached APKs
- Pull requests to `main` / `master` — runs tests and builds the APK as an Actions artifact for review

### Downloading Built APKs
Anyone can download the latest APK directly from the repository's **Releases** sidebar (**`ConsoleS Latest APK`** → **Assets** → **`ConsoleS-debug.apk`**) without logging into GitHub or extracting a ZIP file.

### Optional: Signed Release APK Secrets
Debug APKs build automatically with zero configuration. To also generate a signed **Release APK** in GitHub Actions, add these Repository Secrets under **Settings → Secrets and variables → Actions**:

| Secret Name | Description |
| --- | --- |
| `RELEASE_KEYSTORE_BASE64` | Base64-encoded `.jks` upload keystore (`base64 -w 0 my-upload-key.jks`) with key alias `upload` |
| `STORE_PASSWORD` | Keystore password |
| `KEY_PASSWORD` | Key password for the `upload` alias |

---

## Author

**CodeShubham102**
- GitHub: [github.com/codeShubham102](https://github.com/codeShubham102)
- YouTube: [youtube.com/@legend_hackeryt](https://www.youtube.com/@legend_hackeryt)
