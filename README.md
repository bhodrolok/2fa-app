<p align="center">
  <img src="assets/2fa.svg" width="150"/>
</p>
<h1 align="center">2fa</h1>
<h4 align="center">The modern privacy and security focused two factor authenticator for HOTP, TOTP and Steam Guard codes</h4>
<p align="center">
    <img src="assets/mustang-preview-2fa-light.webp" width="17%"/>
    <img src="assets/mustang-preview-2fa-dark.webp" width="17%"/>
    <img src="assets/mustang-preview-2fa-pitch-black.webp" width="17%"/>
</p>

### Overview

2fa is the modern privacy and security focused two factor authenticator. It is very easy to use and delivers exceptional security through modern cryptographic algorithms. The core is written in Rust and the app works fully offline without Google Play Services.

This fork is adapted from [979/2fa](https://codeberg.org/979/2fa) and adds Android 12 compatibility.

### Minimum Android Version

- Android 12 (API 31) or newer.
- Current builds support ARM64 (`arm64-v8a`) devices.
- On Android 12, the app uses the system language. In-app language overrides require Android 13 or newer.

### Fork identity and installation

Standard builds from this fork (used for GitHub releases) use the application ID `io.github.bhodrolok.twofactorauthenticator`. The Android/Kotlin namespace remains `app.ninesevennine.twofactorauthenticator`; the `accrescent` and `play` flavors keep their own application IDs.

Because the fork has a different application ID and its own signing key, it cannot update an upstream `app.ninesevennine.twofactorauthenticator` installation in place, and upstream cannot update a fork installation in place. Android treats them as separate apps, so both can be installed side by side. To migrate to the fork:

1. In the existing app, open **Settings -> Management -> Export** and save an encrypted `.2fa` export using a passphrase you will remember. **Export to Aegis** (`.json`) is an alternative.
2. Install the fork APK.
3. In the fork, open **Settings -> Management -> Import** (or **Import from Aegis**), select the exported file, and enter the passphrase.
4. Verify the accounts work before uninstalling the old app.

Android cloud backup is disabled by the app's data extraction rules, so do not rely on cloud backup to move accounts between package IDs. Manual export/import is the supported migration path. App preferences such as theme, icon packs, and passphrase or biometric settings are not part of the `.2fa` export and must be set up again.

### Releases and versioning

Fork releases use semantic versions (`MAJOR.MINOR.PATCH`, with optional `-beta.N`) as both the Gradle `versionName` and the Git tag prefix (`v<versionName>`). `versionCode` increases for every release. See the [latest release](https://github.com/bhodrolok/2fa-app/releases/latest) for the current release and [docs/RELEASING.md](docs/RELEASING.md) for the versioning scheme, release validation, and build details.

### Tech Stack

- **Kotlin and Jetpack Compose:** Native Android interface with Material 3 and Navigation Compose.
- **Rust:** Native application core, exposed to Android through JNI.
- **AndroidX:** CameraX for camera integration and Biometric for biometric authentication.
- **Serialization:** Kotlinx Serialization and Rust Serde for JSON data handling.
- **Build tooling:** Gradle with Kotlin DSL, Cargo, and the Android NDK.

### Features

- Support for TOTP, HOTP, and Steam Guard codes via [`.maFile`](https://cs2central.gg/blog/steam-desktop-authenticator-guide).
- Add accounts via QR codes, OTPAuth links, files, or your gallery.
- Manual export and import of accounts in `.2fa` or Aegis `.json` formats.
- Advanced security features such as passphrases, biometric unlock, screen security, secure clipboard, lock on exit, and intent blocking.
- Highly customizable, with account colors and icon packs, including textured and tinted options.
- And more!

### Security

If you have any security concerns, please reach out to me on [Telegram](https://t.me/rc_exdee).

### Contribute

Continuous integration is manual only and independent of releases. You can run the CI workflow on any candidate branch or `main` whenever you want a standalone check; see [`docs/ci.md`](docs/ci.md) for the Actions UI steps, safe `gh` commands, checks, and toolchain versions. A single tagged manual release dispatch runs the equivalent checks before one protected signing approval and a draft release, so no separate CI run or rehearsal is required; see [`docs/RELEASING.md`](docs/RELEASING.md) for the single-approval commands.

Contributions are welcome. Feel free to [raise an issue](https://github.com/bhodrolok/2fa-app/issues) to report a bug, suggest a feature, or discuss an improvement, or [open a pull request](https://github.com/bhodrolok/2fa-app/pulls) with code or documentation changes.

For bug reports, include your Android version, device model, and steps to reproduce the problem. For larger changes, please open an issue first so the approach can be discussed.