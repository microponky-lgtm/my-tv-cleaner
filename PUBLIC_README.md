<div align="center">

<img src="docs/media/hero-banner.png" alt="My TV Cleaner — Clean your TV from your phone" width="100%" />

<br /><br />

[![Download APK](https://img.shields.io/github/v/release/microponky-lgtm/Android-TV-Cleaner-App?label=download%20APK&color=4F7BFF&style=flat-square)](https://github.com/microponky-lgtm/Android-TV-Cleaner-App/releases/latest)
[![Supported TVs](https://img.shields.io/badge/TVs-540%2B%20profiles%20%C2%B7%20138%2B%20brands-6366F1?style=flat-square)](#-adaptive-tv-experience)
[![Fire OS](https://img.shields.io/badge/Fire%20OS%205--8-FireGlass%20Home-38BDF8?style=flat-square)](#-fire-tv-users-fire-os-5--6--7--8)
[![Android 9+](https://img.shields.io/badge/phone-Android%209%2B-34D399?style=flat-square)](#-download--install)
[![License: MIT](https://img.shields.io/badge/licence-MIT-F59E0B?style=flat-square)](LICENSE)

<h2>A fast, ad-free phone app for Android TV, Google TV &amp; Amazon Fire TV.<br />No laptop. No root. 100% reversible over Wi-Fi.</h2>

<p>
  <a href="#-download--install"><strong>Download</strong></a> &nbsp;·&nbsp;
  <a href="#-get-it-with-obtainium"><strong>Get it with Obtainium</strong></a> &nbsp;·&nbsp;
  <a href="#-how-it-works"><strong>How it works</strong></a> &nbsp;·&nbsp;
  <a href="#-fire-tv-users-fire-os-5--6--7--8"><strong>Fire TV Guide</strong></a> &nbsp;·&nbsp;
  <a href="#-already-using-cleanyourtv"><strong>Switching from CleanYourTV</strong></a> &nbsp;·&nbsp;
  <a href="#-power-tools-pro"><strong>Power Tools</strong></a> &nbsp;·&nbsp;
  <a href="#-is-it-safe"><strong>Is it safe?</strong></a> &nbsp;·&nbsp;
  <a href="CHANGELOG.md"><strong>Changelog</strong></a>
</p>

<p><sub>Built-in <strong>Check for updates</strong> (or Obtainium) keeps My TV Cleaner up to date automatically from this repository.</sub></p>

<br />

<img src="docs/media/workflow-demo.gif" alt="My TV Cleaner 4-step workflow demo" width="92%" />

</div>

<br />

## How it works

<table>
  <thead>
    <tr>
      <th align="center" width="33%">1. Connect</th>
      <th align="center" width="33%">2. Analyse</th>
      <th align="center" width="33%">3. Clean</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td align="center"><img src="docs/media/step-1-connect.png" alt="Step 1: Connect" width="240" /></td>
      <td align="center"><img src="docs/media/step-2-analyse.png" alt="Step 2: Analyse" width="240" /></td>
      <td align="center"><img src="docs/media/step-3-clean.png" alt="Step 3: Clean" width="240" /></td>
    </tr>
    <tr>
      <td align="center">Finds your Android TV, Google TV, or Fire TV Stick on your Wi-Fi—including legacy <strong>Fire OS 5</strong> via ADB <code>shell</code> v1 fallback.</td>
      <td align="center">Scans against <strong>540+ community TV profiles</strong> and shows every ad, tracker, and bloat app before touching anything.</td>
      <td align="center">Saves a <strong>restore point first</strong>, disables clutter safely, and unlocks <strong>Live TV Preview</strong>, <strong>Power Tools Pro</strong>, or <strong>FireGlass Home</strong>.</td>
    </tr>
  </tbody>
</table>

<br />

## Adaptive TV Experience

My TV Cleaner automatically detects your TV platform and adapts its interface—showing only the tools designed for that device:

| Feature | Android TV / Google TV (Android 9–14) | Amazon Fire TV (Fire OS 5 / 6 / 7 / 8) |
| :--- | :---: | :---: |
| **Wi-Fi ADB Discovery & Pairing** | ADB `shell_v2` | ADB `shell_v2` + **`shell` v1 fallback** (Fire OS 5.2.9.5) |
| **Safe Debloat & Restore Point** | 540+ verified TV profiles | Auto-deselects blocked system packages on Fire OS 5 |
| **Ad-Free Home Screen** | **CleanYourTV Launcher v3.6** + Live TV Preview | **FireGlass Home v1.1.0** (zero-brick, `< 90 KB`, 60fps) |
| **Stock Launcher Safety** | Reversible 1-tap restore | **Never disabled or removed** (`com.amazon.tv.launcher` stays intact) |
| **Power Tools Pro (4 Tabs)** | Remote, Speed, RAM Boost, Apps, Sideload | Remote, Speed, RAM Boost, Apps, Sideload + **Live FireGlass Customizer** |

<br />

## Fire TV Users (Fire OS 5 / 6 / 7 / 8)

<div align="center">
  <img src="docs/media/fireglass-showcase.png" alt="FireGlass Home and Phone Customizer Showcase" width="94%" />
</div>

<br />

Amazon blocks disabling its stock launcher on Fire OS `5.2.9.5` and newer Fire OS builds. Instead of risky root hacks, **My TV Cleaner** bundles **FireGlass Home**—an ultra-light (`< 90 KB`), pure-Java liquid glass home screen engineered specifically for 1 GB RAM Fire TV Sticks:

- **Zero-Brick Guarantee:** `com.amazon.tv.launcher` is **never** disabled, hidden, or uninstalled. Before installing, My TV Cleaner backs up your animation scales and package list, verifies every step, and rolls back automatically if anything fails.
- **4-Layer Zero-Flash Home Return:** Runs as a silent Foreground Service (immune to Low Memory Killer), watches `ActivityManager` at intent dispatch + `ACTION_CLOSE_SYSTEM_DIALOGS` + `UsageStatsManager` fallback, and raises an instant (`< 150 ms`) non-focusable dark glass transition curtain paired with `PendingIntent.send()` to mask Amazon's ad screen.
- **Liquid Glass Polish at 60fps:** Bottom-anchored **dynamic 16:9 frosted dock** (automatically hugs 1–6 pinned apps), single-click Down/Up scrolling, unclipped outer glass focus halos, custom frosted TV context menu with **Move Left / Move Right**, and **6 curated cinematic wallpapers** (*Midnight Glass*, *Twilight Mist*, *Aurora Ribbon*, *Ember Dusk*, *Ocean Depth*, *Pure OLED*).
- **Individual Adjustable Widgets:** Toggle **Clock & Date**, **24-Hour Time**, **Wi-Fi**, **Free RAM**, and **Free Storage** independently, plus pick **Dock Columns (`4` / `5` / `6`)** right from your TV or phone.
- **Live Phone Customizer:** From **Power Tools → Speed**, switch wallpapers, toggle widgets, run **1-Tap Hide Amazon Bloat**, or search, hide, pin, and reorder apps on your Fire Stick in real time.

### Fire TV Quick Setup (60 Seconds)
1. On your Fire TV Stick, go to **Settings → My Fire TV → Developer Options** → turn **ADB Debugging ON** and **Apps from Unknown Sources ON**.
2. Open **My TV Cleaner** on your phone (same Wi-Fi), connect to your Fire Stick's IP, and approve **"Allow USB debugging?"** on your TV remote.
3. Open **Power Tools → Speed** → tap **Backup & Install** under **FireGlass Home (Fire OS · Safe)**.
4. Want Amazon's stock home screen anytime? Click the **Fire TV Home** tile on your TV (temporary) or tap **Restore Stock** in **Power Tools → Speed** (full uninstall + restores your backed-up animation scales).

<br />

## Already Using CleanYourTV?

If you already installed the original **Clean Your TV** phone app or used **Gathin's CleanYourTV** script from a PC on your TV, switching to **My TV Cleaner** is completely safe and takes under a minute:

### 1. Upgrading from the old Clean Your TV phone app
- **No need to uninstall first:** My TV Cleaner uses its own package ID (`com.microponky.tvcleaner`), so it installs cleanly side-by-side without colliding with the old app's signing key.
- Once you connect your TV in My TV Cleaner and verify everything looks great, you can safely uninstall the old phone app if you wish.

### 2. TVs that already have Gathin's Launcher installed (from PC or old app)
- **Make it yours works immediately:** My TV Cleaner automatically detects your existing `com.gathin.tvhome` installation and unlocks **Make it yours** (themes, wallpapers, dock, widgets, and Live TV Preview) right away—you won't lose your current setup.
- **Updating to bundled Launcher v3.6:** If your TV currently has an older launcher signed with a different key, go to **Home Screen → Update / Reinstall** (or use **Power Tools → Apps** to cleanly reinstall) so future launcher updates happen in 1 tap with zero signature conflicts.
- **Your existing debloat & restore points stay safe:** My TV Cleaner reads your TV's live package state over Wi-Fi and never overwrites or resets your TV's existing disabled apps unless you ask it to.

<br />

## Power Tools Pro

All heavy tooling runs on your **phone**, keeping your TV completely bloat-free:

- **Remote:** Low-latency Wi-Fi D-Pad, Back/Home/Menu, Media & Volume controls, HDMI Inputs, and **Phone Keyboard → TV** (type long emails and passwords from your phone).
- **Speed:** **Live TV Health** (RAM, Storage, Active App, Launcher status), **Animation Speed Tuner** (`0x Instant` / `0.5x Snappy` / `1.0x Stock`), **Boost RAM & Cache**, **Post-Update Drift Check**, **1-Tap Live TV Screenshot** (saves straight to your phone's Gallery), and **Safe Reboot**.
- **Apps:** View user-installed TV apps to **Open**, **Force Stop**, or **Uninstall** cleanly.
- **Sideload:** Pick any `.apk` on your phone and stream-install it directly to your TV over Wi-Fi (works on both Android TV and Fire OS 5).

<br />

## Download & Install

1. Download **`MyTVCleaner-vX.Y.Z.apk`** from the **[Latest Release](https://github.com/microponky-lgtm/Android-TV-Cleaner-App/releases/latest)** page on your Android phone (Android 9+).
2. Tap the downloaded APK and allow **"Install from this source"** when prompted.
3. Future updates are permanently signed with the same key—just open **Settings → Check for updates** inside the app to update in-place.

### Get it with Obtainium
If you use **[Obtainium](https://github.com/ImranR98/Obtainium)**, add this repository URL to receive automatic verified updates:
```text
https://github.com/microponky-lgtm/Android-TV-Cleaner-App
```

<br />

## Is it safe?

- **100% Reversible:** Every debloat or launcher install saves a backup first. You can restore disabled packages or stock Fire TV settings in one tap.
- **Zero Root & Zero System-File Edits:** Uses standard ADB over local Wi-Fi only—never unlocks bootloaders, never flashes partitions, and never disables Amazon's stock Fire TV launcher.
- **Protected Essentials:** Wi-Fi, Play Store, Bluetooth/remote services, HDMI inputs, and system stability packages are explicitly protected by community-tested guardrails.
- **Open & Transparent:** Permanently signed APKs include a published `.sha256` checksum on every GitHub Release.

<br />

## Credits & Licence

Built on the MIT-licensed **[Clean Your TV](https://github.com/Gathin23/cleanyourtv)** project by Gathin and **[cleanyourtv-app](https://github.com/udhaykumarbala/cleanyourtv-app)** by udhaykumarbala, with `dadb` (Apache 2.0) and the Outfit typeface (SIL OFL 1.1). Released under the **[MIT License](LICENSE)**.
