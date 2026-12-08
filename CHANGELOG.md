# Changelog

All notable changes to **My TV Cleaner** (`com.microponky.tvcleaner`) and bundled **FireGlass Home** (`com.microponky.firehome`).

## [1.3.1] - 2026-12-08
### Fixed
- **Critical Fire OS 5 Boot Safety Fix (`BootReceiver.java`):** Removed early pre-boot `CONNECTIVITY_CHANGE` / `WIFI_STATE_CHANGE` triggers and boot-time overlay curtain that launched FireGlass before Fire OS `SystemServer` finished initializing (preventing the 2-minute boot stall / "Optimizing system storage" soft-reboot). Boot auto-start now runs strictly post-boot via `BOOT_COMPLETED` / `USER_PRESENT`.
- **Locked 60fps Sliding Glass Morph (`MainActivity.java`):** Removed all `setTranslationZ()` calls (which triggered expensive Mali-450 software shadow projection on every glide frame), pinned `mFocusMorphFrame` to a GPU `LAYER_TYPE_HARDWARE` layer, and tuned glide timing to a crisp `170 ms` `DecelerateInterpolator(1.8f)` for buttery high-frame-rate sliding across the dock and grid.

## [1.3.0] - 2026-12-08
### Added & Polished
- **True Sliding Liquid-Glass Focus Morphing Frame:** Added a floating Gathin-style liquid-glass focus frame that glides smoothly with spring physics and specular edge glow across the dock, All Apps grid, and header pills.
- **Early-Boot Auto-Start:** Launches FireGlass Home 60–120 seconds faster after a Fire Stick reboot by hooking early boot and network-ready triggers ahead of the delayed stock `BOOT_COMPLETED` broadcast.
- **Premium Unclipped Animated FireGlass Loading Curtain:** Fixed right-edge typography clipping on the transition curtain and upgraded it with a smooth breathing `"FireGlass"` logo pulse and a fluid cyan liquid-glass wave bar.
- **Clean Formatted In-App Changelog Popup & Auto-Changelog Public Releases:** Added `formatReleaseNotes()` to strip raw Markdown syntax and the redundant `Verification / SHA-256` footer from the in-app update dialog, paired with automatic `CHANGELOG.md` extraction in `promote-release.yml` so every GitHub Release and in-app popup shows real version release notes automatically.

## [1.2.2] - 2026-12-08
### Polished
- **Real PNG Fire TV App Icon & 320×180 Leanback Banner:** Replaced vector XML icon/banner (which Fire OS 5 / API 22 rendered blank in My Apps) with supersampled obsidian-indigo liquid-glass PNG mipmaps (`mdpi`–`xxxhdpi`) and a 320×180 `ic_banner.png`.
- **Animated Loading Curtain:** Added a smooth breathing `"FireGlass"` pulse and sliding cyan liquid-glass shimmer bar on the 100% opaque obsidian-midnight transition screen.
- **Triple-Wave Surgical Home Redirect:** Fires `PendingIntent.send()` at `0 ms`, `+250 ms`, and `+5050 ms` (the exact millisecond Fire OS 5.2.9.5's 5-second `stopAppSwitches()` lock expires), auto-canceling the instant `MainActivity.onResume()` runs.

## [1.2.1] - 2026-12-08
### Fixed & Polished
- **Restored Smooth Liquid Glass Focus Morphing:** Switched default FireGlass install animation scale from `0.0x` (which disabled Android `ViewPropertyAnimator` durations) to **`0.5x` Snappy**, tuned focus morph to `260 ms` (`130 ms` effective at `0.5x`) with `OvershootInterpolator(1.05f)` spring pop + `1.07f` scale + smooth specular sheen & title cross-fade.
- **100% Opaque Minimalist Transition Curtain:** Switched `HomeWatcherService` curtain to `PixelFormat.OPAQUE` solid obsidian-midnight (`0xFF`) with clean Apple-TV-style `"FireGlass / HOME"` typography (eliminating Amazon ad bleed-through) and extended failsafe to `7500 ms` to eliminate the 0.2s flash before `MainActivity.onResume()`.
- **Guaranteed Auto-Start After TV Reboot (`BootReceiver.java`):** Added a `+6500 ms` post-`stopAppSwitches()` `AlarmManager.setExact()` takeover alongside immediate + `+1500 ms` boot launches and boot curtain.
- **Flagship FireGlass App Icon:** Upgraded `ic_launcher.xml` from a plain blue box to a crisp obsidian-indigo glass home emblem.

## [1.2.0] - 2026-12-08
### Added
- **Native In-App APK Downloader & Auto-Updater (`InAppUpdater.kt`):** Automatic startup check (6-hour throttle) against `microponky-lgtm/Android-TV-Cleaner-App` releases, obsidian-indigo update dialog displaying live release notes/changelog, in-app APK streaming with progress bar, automatic `.sha256` verification, and native Android `FileProvider` install prompt (no browser redirect to GitHub).
- **Auto-Start on TV Reboot (`BootReceiver.java`):** Automatically launches FireGlass Home on `BOOT_COMPLETED` via `PendingIntent.send()` with a +3s `AlarmManager.setExact()` follow-up so FireGlass takes over cleanly after every Fire Stick restart.
- **Branded Zero-Flash Glass Curtain:** Upgraded the `<150 ms` overlay transition curtain with a centered frosted `"FireGlass Home"` pill over the obsidian-indigo theme gradient.

### Fixed
- **Eliminated All Shared Drawables (`MainActivity.java`):** Replaced shared focus halo, widget chip, and header pill drawables with dedicated per-view factory instances + `requestLayout()` on telemetry updates—fixing the cut right border on `RAM` widget pills, the shrinking ghost glow box when navigating from All Apps up to a 5-app Dock, and stale background glow when switching 4/5/6 columns.
- **True Smooth Liquid Glass Focus Morphing:** Added per-tile dedicated outer focus halo + inner top specular sheen layers with smooth `110ms` alpha/scale cross-fade and `100ms` title cross-fade at 60fps.
- **Dynamic 4 / 5 / 6 Column Dock & Grid Sync:** Changing dock columns cleanly rebuilds both dock and All Apps grid with proportional 16:9 tiles.
- **Settings / Wi-Fi → Home Fix:** Reduced temporary watcher pause from `8000 ms` to `1500 ms` (relying on the permanent Settings/HUD whitelist) so pressing Home from Settings or Wi-Fi returns to FireGlass Home immediately.

## [1.1.0] - 2026-12-07
### Added
- **4-Layer Zero-Flash Home Return (Fire OS):** Promoted `HomeWatcherService` to a silent Foreground Service (`startForeground`) for LMK immunity, switched primary detection to `logcat -b system` (`START u0` intent dispatch) + `ACTION_CLOSE_SYSTEM_DIALOGS` + `UsageStatsManager` fallback, and added an instant `<150 ms` non-focusable `TYPE_SYSTEM_ALERT` dark glass transition curtain paired with `PendingIntent.send()`.
- **Individual Adjustable Widgets & Dock Density:** Independent live toggles for Clock/Date, 24-Hour Time, Wi-Fi, Free RAM, and Free Storage plus Dock Columns (`4` / `5` / `6`) configurable from both the TV frosted menu and the phone app.
- **Adaptive Power Tools UI:** Automatically shows FireGlass Home controls only on Amazon Fire OS devices (Fire OS 5/6/7/8) and hides them completely on Android TV / Google TV devices.

### Fixed
- Fixed stretched borders when fewer than 6 apps were pinned by switching the dock to a horizontally centered `WRAP_CONTENT` capsule with locked 16:9 tile sizing.
- Fixed telemetry widget text clipping with single-line ellipsis truncation and responsive compact padding.
- Polished liquid glassmorphism across dock, header pills, widget chips, and frosted TV context menu at 60fps.

## [1.0.0] - 2026-12-07
### Added
- Bottom-anchored 6-slot dock in a full-viewport hero layout with single-click Down/Up scrolling and removed `"ALL APPS"` header.
- Unclipped outer glass focus halo (`1.06f`, `80 ms`) + `16dp` rounded inner banners and full-bleed redesigned glass cards for Appstore, Settings, Fire TV Home, and sideloaded apps.
- Custom frosted-glass TV Context Menu overlay (replacing stock Android `AlertDialog`) with live **Move Left / Move Right** dock reordering and inline Wallpaper & Widgets panel.
- 6 curated cinematic cached wallpapers: **Midnight Glass**, **Twilight Mist**, **Aurora Ribbon**, **Ember Dusk**, **Ocean Depth**, and **Pure OLED**.
- Phone-side 2×3 wallpaper grid, Live Widget Strip toggle, and `◀` / `▶` pinned dock reordering.

### Fixed
- Fixed Fire OS 5 Settings button bouncing back to Fire TV Home by removing `Settings.ACTION_SETTINGS` and probing exported Fire OS Settings activities with Settings/HUD whitelisting.
- Deduplicated Prime Video aliases (`com.amazon.avod` / `com.amazon.firebat`).

## [0.9.0] - 2026-12-07
### Added
- Phone-side FireGlass Customizer (`ConfigReceiver` live ADB broadcasts for wallpapers, 1-tap Hide Amazon Bloat, Show All Hidden, and searchable Hide/Pin app manager).
- Auto-deselect blocked system packages on fresh Fire OS 5 (`SDK <= 22`) scans in `SetupMachine`.

### Fixed
- Rewrote FireGlass Home rendering for 60fps on 1 GB RAM / Mali-450 (removed per-frame radial glow `ValueAnimator`, `setElevation()`, and per-focus drawable allocations).

## [0.8.0] - 2026-12-07
### Added
- ADB `shell` v1 fallback (`Wire.kt`, `Streams.kt`, `Connection.kt`, `AdbSessionManager.kt`, `AdbTvSession.kt`, `Support.kt`) and SDK < 24 `push` + `pm install -r` installer for Fire OS 5.2.9.5 (`API 22`).
- Initial pure-Java **FireGlass Home** (`minSdk 22`, v1+v2 signed) with 1-tap Backup, Install, Verify, and Auto-Rollback in Power Tools.

## [0.7.2] - 2026-12-06
### Added
- 4-tab native `CytTheme`/`Glass` **Power Tools Pro** (`Remote | Speed | Apps | Sideload`), TV Animation Speed Tuner (`0x`/`0.5x`/`1.0x`), Live TV Screenshot (`MediaStore`), Installed TV App Manager, permanent PKCS12 signing, custom adaptive icon, and 2-repo public release pipeline (`promote-release.yml`) with in-app **Check for updates**.

## [0.6.0] - 2026-12-06
### Added
- Rebranded to **My TV Cleaner** (`com.microponky.tvcleaner`), obsidian-indigo dark glass UI overhaul, 541 auto-imported TV profiles, 1-click upstream sync (`sync-upstream.yml`), and Live TV Preview & Widgets.
