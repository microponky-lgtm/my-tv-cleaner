# My TV Cleaner (`my-v1`) — Deploy & Signing Guide

This guide walks you through applying the `my-tv-cleaner` upgrade zip to your `my-v1` branch, downloading your cloud-built APK from GitHub Actions, and optionally adding a permanent signing key so future updates install right over the existing app without losing settings.

> **App Identity:** `com.microponky.tvcleaner` (`v0.6.0-myv1`, versionCode `34`). Because it has its own package ID, it installs cleanly alongside upstream CleanYourTV without conflicts.

---

## Part 1: Apply the Upgrade Zip to `my-v1`

Choose **Option A** (fastest, recommended on a Windows PC) or **Option B** (browser-only via GitHub Web UI).

### Option A: Windows PC (`git push`) — Recommended

1. Open **PowerShell** (or Git Bash) and clone your repo if you haven't already:
   ```powershell
   git clone --recurse-submodules -b my-v1 https://github.com/microponky-lgtm/my-tv-cleaner.git
   cd my-tv-cleaner
   ```
   *(If you already have the folder, run `git checkout my-v1` and `git pull`.)*
2. Extract the upgrade zip **directly into the root of the `my-tv-cleaner` folder**, choosing **Replace all files** when Windows asks.
3. Check the changed files, commit, and push:
   ```powershell
   git status
   git add -A
   git commit -m "Upgrade to v0.6.0-myv1"
   git push origin my-v1
   ```
4. Pushing to `my-v1` automatically starts the **Build My TV Cleaner APK** workflow on GitHub Actions.

### Option B: GitHub Web UI (No PC Git Required)

1. Unzip the upgrade zip on your computer or phone so you can see the folders inside (`app/`, `.github/`, etc.).
2. Open your repository on GitHub (`https://github.com/microponky-lgtm/my-tv-cleaner`) and switch the branch dropdown at the top-left to **`my-v1`**.
3. For each folder in the zip:
   - Click into the matching folder in GitHub (or stay at the repo root for top-level files).
   - Click **Add file → Upload files**.
   - Drag and drop the files (or folders) into the upload box.
   - Click **Commit changes** directly to `my-v1`.
4. Note for `.github/workflows/build-my-apk.yml`: GitHub Web UI sometimes restricts uploading workflow files via drag-and-drop. If it blocks the upload, click **Add file → Create new file**, type `.github/workflows/build-my-apk.yml`, paste the file contents, and commit to `my-v1`.

---

## Part 2: Download & Install Your APK

1. On GitHub, open the **Actions** tab.
2. Click the latest **Build My TV Cleaner APK** run (you can also trigger one manually anytime with **Run workflow**).
3. Wait for the green checkmark (~3–5 minutes thanks to single-flavor `:app:assembleFullDebug`).
4. Scroll to the **Artifacts** section at the bottom and download **`my-tv-cleaner-apk`**.
5. Unzip it:
   - **Before adding signing secrets:** install **`app-full-debug.apk`**.
   - **After adding signing secrets (Part 3):** install **`app-full-release.apk`** (smaller, optimized, and permanently signed).

---

## Part 3 (Optional): Add Permanent Signing Secrets for Seamless Updates

Without a permanent signing key, GitHub Actions generates a fresh temporary debug key on every run, which means Android requires uninstalling the old debug APK before installing a newer one. Adding your own keystore once solves this permanently.

### Step 1: Generate Your Keystore (One Time on Windows)

Make sure Java (JDK 17 or 21) is installed, then open **PowerShell** in a safe private folder (such as `C:\Users\<YourName>\Documents\AndroidKeys` — **never** inside your Git repo):

```powershell
keytool -genkeypair -v `
  -keystore my-tv-cleaner-release.p12 `
  -storetype PKCS12 `
  -alias mytvcleaner `
  -keyalg RSA -keysize 2048 -validity 10000
```

- Enter a strong password when prompted (remember it — you'll use the same password for both keystore and key).
- Fill in your name/org (or press Enter to accept defaults) and type `yes` to confirm.
- **Back up `my-tv-cleaner-release.p12` and your password** in a password manager or encrypted cloud backup. Never commit this file to GitHub.

### Step 2: Convert the Keystore to Base64

In the same PowerShell window, run:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("my-tv-cleaner-release.p12")) | Set-Clipboard
```

This copies the single-line Base64 string directly to your clipboard.

### Step 3: Add the 4 Secrets to GitHub

1. Open your GitHub repo → **Settings** → **Secrets and variables** → **Actions**.
2. Click **New repository secret** four times and add:

| Secret Name | Value |
| :--- | :--- |
| `APP_KEYSTORE_B64` | Paste the Base64 string from your clipboard |
| `APP_KEYSTORE_PASS` | Your keystore password from Step 1 |
| `APP_KEY_ALIAS` | `mytvcleaner` (or the alias you chose in Step 1) |
| `APP_KEY_PASS` | Your key password (same as `APP_KEYSTORE_PASS` for PKCS12) |

3. Go to **Actions → Build My TV Cleaner APK → Run workflow**.
4. The workflow automatically detects all 4 secrets, builds `:app:assembleFullRelease`, aligns and signs it with `zipalign` + `apksigner` (v2/v3), verifies the signature, and includes **`app-full-release.apk`** inside the `my-tv-cleaner-apk` artifact.

*(Note: When switching from `app-full-debug.apk` to `app-full-release.apk` for the very first time, uninstall the debug app once. Every future `app-full-release.apk` will update smoothly in place.)*
