# DiffLens

[![Android CI](https://github.com/CCDC321/jianwei/actions/workflows/android.yml/badge.svg)](https://github.com/CCDC321/jianwei/actions/workflows/android.yml)
[![License: Apache-2.0](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)
[![API](https://img.shields.io/badge/minSdk-26%20%7C%20targetSdk-34-brightgreen.svg)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-1.9-7F52FF.svg)](https://kotlinlang.org/)

[简体中文](README.md)

> Use the previous build as a mirror; inspect every subtle change.

**DiffLens** (Chinese name: **鉴微 / JiànWēi**) is a local snapshot and diff tool for Android updates, flashing, and ROM porting.

It answers one question:

> What actually changed between two system states — before/after an OTA, before/after flashing, or between two ported builds?
> OS/kernel/baseband versions, partition fingerprints and sizes, app versions, system properties, and added/removed/modified files.

The snapshot concept is inspired by [LibChecker](https://github.com/LibChecker/LibChecker/), but DiffLens focuses on **archivable, shareable whole-build diffs** for ROM porting and regression checks rather than the SDKs inside a single app.

Current version: **0.1.0 (early usable release)**. The collect → save → compare → export flow works; deeper component analysis is still on the roadmap.

---

## Features

### Works without root (default)

The app **does not invoke `su` or prompt for root by default**. Using public APIs and world-readable nodes, it collects:

- Brand, manufacturer, model, device codename;
- Android release, SDK level, security patch level;
- Fingerprint, Build ID, incremental version, build type/tags/time;
- Kernel version (`/proc/version`) and radio/baseband version (`Build.getRadioVersion()`);
- Bootloader, hardware platform, SoC model, supported ABIs;
- **Per-partition build fingerprints and timestamps** (`Build.getFingerprintedPartitions()`, API 29+);
- Full `getprop` output and readable per-partition `build.prop`;
- Mount points, filesystem types, read-only flags and capacity from `/proc/mounts` and `df`;
- Installed packages: version name/versionCode, first-install and last-update time, system-app flag.

Since Android 10, persistent identifiers such as IMEI and serial require the privileged
`READ_PRIVILEGED_PHONE_STATE` permission. DiffLens **does not request or read them**.

### Optional advanced root mode

After explicitly enabling it in the System screen and granting su in KernelSU/Magisk, DiffLens additionally collects:

- `/dev/block/by-name` logical partition mapping;
- Restricted `build.prop`, mount and capacity details;
- File metadata for key directories: path, size, mtime, octal permissions, UID/GID, and SELinux context.

Root is an explicit switch. When disabled, no `su` command is executed. Root collection runs read-only commands and never modifies partitions.

### Snapshots and comparison

- Save the current state with a note (e.g. `before-update`, `build-X`);
- Optionally **auto-compare with the previous snapshot** after saving;
- Manually assign any two snapshots as A (old) / B (new), or compare the latest two with one tap;
- Changes grouped into **System / Partitions / Apps / Properties / Files**;
- Export a standalone **HTML report** and structured **JSON** for sharing, archiving, or scripting.

### Lightweight change detection

DiffLens does **not hash every file by default**. It uses a fast fingerprint of

```
size + modification time + mode + SELinux context
```

and separates:

- **Substantive changes**: size, mode, security context, or hash (when available) changed;
- **Timestamp-only changes**: only mtime differs, common after a full reflash; these are categorized separately to reduce noise.

File scanning is off by default and can be enabled per directory:
`/system`, `/vendor`, `/product`, `/system_ext`, `/odm`, `/system_dlkm`, `/vendor_dlkm`, `/mi_ext`.

---

## Typical workflow

1. Before an update or flash, save a snapshot labeled “before”.
2. Afterward, save another snapshot and keep “compare with previous” enabled.
3. Review changes by category or export HTML/JSON.
4. Compare any two historical snapshots as A/B, e.g. two ported builds.

---

## Storage and privacy

- The app requests **no Internet permission**; snapshots stay in private storage and are never uploaded.
- Snapshots are transparent JSON files:

```
/data/data/com.ccdc321.jianwei/files/snapshots/<id>/snapshot.json
/data/data/com.ccdc321.jianwei/files/snapshots/index.json
Android/data/com.ccdc321.jianwei/files/exports/*.html | *.json
```

- Exports use the system share sheet / FileProvider.
- Uninstalling removes private storage; export important snapshots first.

`QUERY_ALL_PACKAGES` is used only to enumerate installed apps. The app is distributed via APK / GitHub Releases rather than Google Play.

---

## Build from source

JDK 17, Android SDK Platform 34, Build-Tools 34.0.0, Gradle 8.9 (bundled wrapper).

```bash
./gradlew :app:assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`. Pushes to `main` trigger GitHub Actions, which builds and uploads the APK artifact.

---

## Roadmap

- [ ] App components, native libraries and ABI analysis;
- [ ] Content hashing and text diff for small config files (`build.prop`, `etc/*.xml`, …);
- [ ] PC-side Python tool generating compatible JSON from extracted ROM images/directories;
- [ ] Snapshot import/export, compression and migration;
- [ ] Diff ignore rules, search and tags;
- [ ] Room indexing and pagination for large file trees;
- [ ] Signed releases and GitHub Releases.

---

## Device notes (tested on HyperOS/MIUI)

- **Empty kernel version**: On Android 16+ and some ROMs, SELinux denies ordinary apps reading `/proc/version`. DiffLens falls back to the `uname()` syscall for the kernel release (including suffixes such as `-CoCo-`); root mode additionally reads the full `/proc/version` toolchain string.
- **Where custom ROM tags live**: Ports often store their tag in `ro.miui.cust_incremental` (in the `product` partition build.prop) or `ro.modversion`, while `Build.DISPLAY`, `Build.VERSION.INCREMENTAL` and the fingerprint keep the base ROM values. In a cross-version port, per-partition incrementals intentionally differ (system/system_ext vs vendor bases). DiffLens highlights the custom ROM version separately and lets you search every property.
- **Only the app itself is listed**: HyperOS/MIUI’s “get installed apps” control (`MIUIOP 10022`) may filter results even when `QUERY_ALL_PACKAGES` is granted. Root mode best-effort runs `appops set <pkg> 10022 allow` and falls back to root `pm list packages --show-versioncode`. You can also allow it in system settings or via:
  ```bash
  adb shell appops set com.ccdc321.jianwei 10022 allow
  ```
- **adb input taps are blocked**: HyperOS requires the separate “USB debugging (Security settings)” toggle for `input tap`; this is unrelated to the app.

## Limitations

- Root file collection relies on the device’s `toybox find/stat`; the SELinux column is best-effort. Differences are recorded in each snapshot’s `warnings`.
- DiffLens currently compares the **running system**. Offline `super.img`/package comparison is planned via a PC extraction script and importable manifests.
- `Build.getFingerprintedPartitions()` requires API 29+.
- Real-device coverage is limited; Issues with snapshot JSON or logs are welcome.

---

## Credits and license

- [LibChecker](https://github.com/LibChecker/LibChecker/) (Apache-2.0): inspiration for snapshots and app information. No source code was copied.
- [topjohnwu/libsu](https://github.com/topjohnwu/libsu): root research; the current build uses a small built-in shell wrapper.

[Apache License 2.0](LICENSE)
