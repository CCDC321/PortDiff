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

<p>
  <img src="docs/screenshots/home.png" alt="DiffLens snapshot home" width="280" />
  <img src="docs/screenshots/diff.png" alt="Old and new value comparison" width="280" />
  <img src="docs/screenshots/apps.png" alt="App list and sorting" width="280" />
</p>

Current version: **0.2.2**. The main flow is “save a baseline before updating → tap **Compare now** after updating → review changes or save a second snapshot”. Version labels use a clear hierarchy: user name and extracted short tag first, with the full raw ROM string retained as secondary text. Diff details use mobile-friendly old/new value panels. Property diffs are searchable and `cache_key.*` runtime counters are collapsed by default while remaining available in JSON/HTML exports. The release also includes a single-snapshot browser, localized app names/icons, reversible sorting, component/Native-library inventory, JSON import/export, Download-folder scanning, QR transfer, and real root authorization detection.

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

Root is an explicit switch. When enabled, DiffLens runs `id` and requires real `uid=0`, probing `su` on `PATH`, `/debug_ramdisk/su`, `/system/bin/su`, `/system/xbin/su`, and common Magisk/KernelSU/APatch paths. If authorization fails, the switch rolls back to off and shows the reason. Root collection runs read-only commands and never modifies partitions.

### Snapshots and comparison

The home screen follows one explicit flow:

1. Save a baseline snapshot before updating or flashing;
2. Afterward, tap **Compare now** on that card to collect the live system and open the diff immediately—no mandatory second saved snapshot;
3. Save the new state when you need a permanent archive, or compare any two saved snapshots on the Compare screen.

Details:

- Snapshots can have notes such as `before-update`; the title shows the user name, a compact badge shows an extracted tag such as `CoCoV63`, and the full raw `ro.miui.cust_incremental` string (for example `4.0.100.1_By_CoCoV63.XEQCNXM`) remains as secondary text. If no short tag can be extracted, the full string becomes the primary label;
- The top app bar also shows the current device's short version for quick identification across ported builds;
- Two-snapshot comparison uses explicit **old snapshot / new snapshot** selectors and starts automatically; there is no extra manual “start comparison” button;
- Changes are grouped into **Overview / System / Partitions / Apps / Properties / Files** with counts. Each field uses compact old/new panels, color-coded red/green, with expandable long text;
- Property changes can be searched by key, value, or source. `cache_key.*` service counters are collapsed by default and can be shown with one toggle; raw JSON/HTML exports retain every field;
- App diffs show icons, localized names, package names and version changes, with **changed only / all apps** filtering;
- An app is also marked modified when its components, permissions or native libraries change while its version remains unchanged;
- Export a standalone **HTML report** and structured **JSON** for sharing, archiving, or scripting.

The system back button follows the visible hierarchy: snapshot detail returns to the list first, and Compare/System tabs return to the previous tab instead of leaving the app immediately.

### App details, components and sorting

- The app list shows localized labels, icons, package names, versions, and total usage;
- Sort by name, storage usage, last-update time, or first-install time; tap the active sort field again to reverse ascending/descending order;
- Snapshot collection can include Activities, Services, Receivers, Providers, permissions and Native `.so` file names;
- Diff cards can expand to show added/removed components, permissions and native libraries, with an external-search action for looking up their purpose;
- Open an app to inspect APK/split APK paths, `/data/data`, device-protected data, external `Android/data`, `obb`, and `Android/media`;
- In root mode, selected paths are measured with live `du`; without root, StorageStats APK/data/cache values are shown when available;
- User files are classified locally as installers, archives, videos, audio, images, documents, logs, system libraries, kernel/firmware, configuration, and more.

> For older snapshots or snapshots collected without components, the `components` field is empty. DiffLens does not interpret “components were not collected” as “all components were removed”. Component-level diffs require two new snapshots with component collection enabled.

### Snapshot transfer and import

- Export as a JSON file, share it through the system sheet, or display a QR code;
- On Android 10+, files are written to the public `Download/DiffLens/` directory; older versions use the public Download directory;
- Import through the system file picker, automatic/manual scanning of `Download/DiffLens/`, or camera QR scanning;
- Large snapshots are compressed and split into multiple QR frames that the importer reassembles;
- Importing the same snapshot ID overwrites the previous copy instead of creating a duplicate.

### Forward/backward compatibility

Each JSON snapshot contains `format`, `formatVersion`, `schemaVersion`, and the collecting app version. Unknown fields are ignored, and every newly added model field has a default, so new releases can read older snapshots. A JSON from a newer format version still attempts to parse while warning that unknown fields may be omitted. Explicit migrations and renames are centralized in `SnapshotCompat`.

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

1. Before an update or flash, save a baseline snapshot labeled “before”.
2. After the update or flash, tap **Compare now** on that card; a second saved snapshot is not required.
3. Review system, property, partition, app and file changes, and save the current state if it should be archived.
4. For long-term comparison, choose old/new saved snapshots on the Compare screen or compare any two archives.

---

## Storage and privacy

- The app requests **no Internet permission**; snapshots stay in private storage and are never uploaded.
- Snapshots are transparent JSON files:

```
/data/data/com.ccdc321.jianwei/files/snapshots/<id>/snapshot.json
/data/data/com.ccdc321.jianwei/files/snapshots/index.json
Android/data/com.ccdc321.jianwei/files/exports/*.html | *.json
Download/DiffLens/DiffLens_*.json
```

- JSON can be saved to the public Download directory or shared through the system sheet/FileProvider.
- QR import uses the camera only for on-device decoding; images are neither uploaded nor stored.
- Uninstalling removes private storage, while JSON files in the public Download directory remain. Export important snapshots first.

The app uses `QUERY_ALL_PACKAGES` to enumerate installed apps and `CAMERA` for QR import. It is distributed via APK / GitHub Releases rather than Google Play.

---

## Build from source

JDK 17, Android SDK Platform 34, Build-Tools 34.0.0, Gradle 8.9 (bundled wrapper).

```bash
./gradlew :app:assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`. Pushes to `main` trigger GitHub Actions, which builds and uploads the APK artifact.

---

## Roadmap

- [x] Local inventory and add/remove diff for app components, permissions and native libraries (online rule database not yet integrated);
- [ ] Component-purpose rules, known-SDK labels and deeper ABI analysis;
- [ ] Content hashing and text diff for small config files (`build.prop`, `etc/*.xml`, …);
- [ ] PC-side Python tool generating compatible JSON from extracted ROM images/directories;
- [x] JSON import/export, Download-folder scanning, compressed multi-frame QR transfer;
- [ ] Package-purpose recognition and finer storage classification;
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
