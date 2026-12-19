# Fox Browser Chromium Migration

## Decision

Move Fox Browser from an Android app embedding Android System WebView to a browser built from the Chromium Android browser (Chrome) source tree. This is a full browser-engine migration, not a WebView dependency upgrade.

## Current stable application

- Keep `main` as the working WebView-based Fox Browser until a Chromium build is reproducible and installable.
- Preserve the existing Kotlin implementation and its Fox-specific features as the reference for feature parity.
- Do not remove the existing stable APK workflow or overwrite the stable branch during the migration.

## Target architecture

1. Start from the open-source Chromium Android browser target (`chrome_public_apk`), not Android WebView (`system_webview_apk`).
2. Maintain Fox-specific branding, default homepage, product identity, and browser UI as a patch set against a pinned Chromium revision.
3. Build arm64 first for modern Android phones. Decide whether to add armeabi-v7a only after measuring package size and device requirements.
4. Re-implement and validate Fox features in the Chromium browser layer: homepage/news, tabs, bookmarks, history, downloads, private browsing, settings, reader, and browser menus.
5. Establish a repeatable Chromium revision/update process and security patch cadence before distributing builds.

## Build infrastructure gate

The current `.github/workflows/build-android.yml` builds a small Gradle/WebView project. It cannot build Chromium.

The official Chromium Android build guide currently specifies an x86-64 Linux machine, at least 8 GB RAM (more than 16 GB recommended), and at least 100 GB free disk. It uses `depot_tools`, `fetch android`, GN, and Ninja/Siso, with `autoninja -C out/Default chrome_public_apk` as the browser APK build command.

Therefore:
- Do not try to download/build the entire Chromium source inside the existing standard GitHub-hosted Android Gradle job.
- Provision a persistent Linux x86-64 self-hosted runner or suitable remote build machine with ample RAM, disk, and build cache.
- Keep Chromium source/build artifacts outside this small app repository; store only Fox patches, scripts, configuration, and release metadata here.
- Do not commit generated Chromium source trees or large build outputs to Git.

## Authentication expectations

A full Chromium browser gives Fox browser-level capabilities that WebView does not expose, but it does not guarantee a Google account chooser on every site. Google authentication is controlled by Google, Android account/credential APIs, browser integration, and each website's OAuth/FedCM implementation. Never simulate a successful login by merely displaying or inserting an email address. Never collect or store Google passwords.

## Milestones and acceptance criteria

### M0 — Build infrastructure (blocking)
- Obtain a persistent Linux x86-64 build host meeting Chromium's documented requirements.
- Install Chromium `depot_tools` and required Android build dependencies.
- Pin and record an upstream Chromium revision.
- Complete an unmodified `chrome_public_apk` build and install it on an Android device.

### M1 — Fox-branded Chromium baseline
- Apply Fox name, icon, package/application identity where supported, and initial homepage.
- Produce a reproducible arm64 debug APK.
- Verify launch, navigation, tabs, downloads, file chooser, permissions, and crash-free startup.

### M2 — Fox feature migration
- Port the existing Fox homepage and worldwide news experience.
- Port bookmarks, history, reading list, downloads, tab overview, and browser settings.
- Add feature-by-feature device tests; do not mark a feature complete based on compilation alone.

### M3 — Authentication and privacy validation
- Test Google sign-in on a representative set of major websites, including account chooser behaviour.
- Validate password/autofill integration, cookies, private browsing isolation, site permissions, safe browsing, and HTTPS/security indicators.
- Document cases where a site or Google policy prevents account chooser behaviour.

### M4 — Updates and release readiness
- Define upstream Chromium security update cadence and patch review.
- Configure signed release builds and preserve signing keys securely outside the repository.
- Complete privacy, licensing/attribution, performance, and device compatibility reviews before public release.

## Upstream reference

- Chromium Android build instructions: https://chromium.googlesource.com/chromium/src/+/main/docs/android_build_instructions.md
- Chromium WebView FAQ (distinction between WebView and Chrome): https://chromium.googlesource.com/chromium/src/+/refs/heads/main/android_webview/docs/faq.md

## Current status

Migration branch created from the latest stable Fox Browser commit. No engine switch or Chromium APK is claimed yet. M0 is blocked until a suitable persistent Chromium build host is available.
