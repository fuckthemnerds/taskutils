# Development

Build, test, and packaging instructions for the TaskUtil repository.

## Prerequisites

- Linux (x86_64 or aarch64) with [Nix](https://nixos.org) and flakes enabled.
- No local Gradle wrapper is checked in; Gradle and the JDK come from the Nix
  dev shell.
- For Android builds, the dev shell provides Android SDK platform 35 and build
  tools 35.0.0.

The flake (`flake.nix`) pins `nixpkgs` (see `flake.lock`) and provides JDK 21,
Gradle, `android-tools`, and the Android SDK. The shell exports `JAVA_HOME`,
`ANDROID_HOME`, `ANDROID_SDK_ROOT`, `AAPT2_OVERRIDE`, and adds
`$ANDROID_HOME/platform-tools` to `PATH`.

## Building and testing

Use the wrapper so Gradle runs inside the Nix shell:

```bash
scripts/nix-gradle.sh <gradle tasks...>
```

Examples:

```bash
# Unit tests
scripts/nix-gradle.sh :core:test :cli:test :androidApp:testDebugUnitTest

# CLI distribution
scripts/nix-gradle.sh :cli:installDist

# Debug APK
scripts/nix-gradle.sh :androidApp:assembleDebug
```

The wrapper is equivalent to:

```bash
nix develop . -c bash -c 'gradle -Pandroid.aapt2FromMavenOverride="$AAPT2_OVERRIDE" "$@"'
```

The `aapt2` override points AGP at the Nix-provided binary instead of
downloading one from Maven.

### Artifacts

| Artifact | Path |
|---|---|
| Android debug APK | `androidApp/build/outputs/apk/debug/androidApp-debug.apk` |
| CLI/MCP distribution | `cli/build/install/tasks/bin/tasks` |
| Nix package (CLI) | `result/bin/tasks` (after `nix build .#tasks`) |
| Repository launcher | `./tasks` |

### CLI launcher

`./tasks` is a bash script that:

1. Builds `:cli:installDist` with `scripts/nix-gradle.sh` if the distribution
   is missing.
2. Executes `cli/build/install/tasks/bin/tasks`, directly if `java` is on
   `PATH`, otherwise inside `nix develop`.

The launcher resolves paths relative to its own location, so it needs the
source checkout; symlinking it elsewhere breaks that resolution. For an
installed, declarative CLI use the Nix package below instead.

## Nix package (declarative CLI install)

The flake also builds the CLI/MCP server as a regular Nix package — built from
source, with no Android SDK involved (`--configure-on-demand` keeps
`:androidApp` out of the CLI build):

```bash
nix run .# -- --help      # run without installing
nix profile install .#    # install `tasks` into your profile
nix build .#tasks         # build to ./result
```

On NixOS / home-manager, add this repo as a flake input and include the
package:

```nix
environment.systemPackages = [ inputs.tasks.packages.${pkgs.system}.default ];
# or, in home-manager:
home.packages = [ inputs.tasks.packages.${pkgs.system}.default ];
```

How it works:

- `tasksDeps` is a fixed-output derivation that downloads the Gradle
  dependencies for `:cli:installDist` once and vendors them in plain Maven
  layout, pinned by `depsHash` in `flake.nix`
  (`sha256-CCidswC/Uo0fn/cIg2BSvLRhj9MRkE+Bl9h6jAEfAn0=`).
- `tasksPackage` then builds fully offline (`--offline`) against that vendor
  directory via an init script, and wraps the installed distribution with
  `JAVA_HOME` pointing at the store JDK — no host Java setup needed.
- Outputs: `packages.{tasks,default}` and `apps.default` (for `nix run .#`),
  for `x86_64-linux` and `aarch64-linux`. The dev shell (`nix develop`) is
  unchanged and still provides the Android SDK for app builds.

If dependencies change, `depsHash` changes with them: temporarily put a fake
hash (`sha256-AAAA...=`) in `flake.nix`, run `nix build .#tasks`, and copy
the hash Nix reports on mismatch into `depsHash`.

Notes for maintainers (see the comments in `flake.nix` for detail):

- The deps download wraps Gradle in `timeout` — this is load-bearing. Without
  it, plugin resolution inside the Nix sandbox silently concludes every
  repository is "not found" without making any HTTP requests.
- Downloads are serialized (`--max-workers=1`) with retries and consult
  Google's Maven Central mirror first, because Maven Central rate-limits
  (HTTP 429) Gradle's parallel downloads; the metadata cache is purged
  between attempts, since Gradle otherwise caches a 429 as "not found".
- Plugin ids are resolved straight to their implementation modules
  (`resolutionStrategy`) in both the deps download and the offline build's
  vendor init script. The two mappings must stay in sync.

## Releasing

Releases are built locally (there is no CI):

1. **Bump the version.** There is a single version everywhere: the Android
   `versionName`/`versionCode` in `androidApp/build.gradle.kts`, the editor
   plugin `manifest.json`, and `nix/release.json`. Set all three with:

   ```bash
   node scripts/bump-version.mjs <semver> <versionCode>
   ```

   This also clears any hashes in `nix/release.json` (the new version has no
   published tarballs yet).

2. **Build the assets:**

   ```bash
   node scripts/build-release.mjs            # Linux tarball + Android APK
   node scripts/build-release.mjs --linux    # tarball only (no Android SDK needed)
   node scripts/build-release.mjs --android  # APK only (re-execs in nix develop)
   ```

   The script first checks all three version locations agree, then writes
   `tasks-v<version>-<arch>-linux.tar.gz` (the `:cli:installDist` output,
   built via `nix build .#tasks-src`) and `tasks-v<version>-android.apk` to
   the gitignored `release-out/`, plus `SHA256SUMS.txt`. The Linux build
   also writes the tarball's SRI hash into `nix/release.json` — commit that
   file with the release.

   Android signing is mandatory; the build fails without these env vars
   (the script checks before invoking Gradle, and verifies the APK with
   `apksigner` afterwards):

   ```bash
   ANDROID_KEYSTORE_PATH=/path/to/release.keystore   # or ANDROID_KEYSTORE_BASE64
   ANDROID_KEYSTORE_PASSWORD=...  ANDROID_KEY_ALIAS=...
   ANDROID_KEY_PASSWORD=...       # optional; defaults to the keystore password
   ```

   The production keystore lives outside the repo in `~/.ssh`
   (`taskutil-release.keystore` plus `taskutil-release.password`, both mode
   600, alias `taskutil`). Feed the build from those files, e.g. in fish:

   ```fish
   set -x ANDROID_KEYSTORE_PATH ~/.ssh/taskutil-release.keystore
   set -x ANDROID_KEYSTORE_PASSWORD (cat ~/.ssh/taskutil-release.password)
   set -x ANDROID_KEY_ALIAS taskutil
   node scripts/build-release.mjs --android
   ```

   The recovery copy is in your password manager: entry "TaskUtil release keystore"
   holds the keystore password and the keystore file as an attachment. Losing the keystore means existing installs can
   never be updated in place. Keystore/password files are gitignored
   (`*.keystore`, `*.jks`, `*-release.password`) as a guard.

   The Gradle build runs with `--no-daemon` so the daemon sees the signing
   env vars, and retries up to 3 times (cold Gradle/Maven downloads
   occasionally hit HTTP 429).

   For a quick signed APK to test on your phone without the production
   keystore, use:

   ```bash
   scripts/build-test-apk.sh
   ```

   This builds the `staging` variant (R8/minification enabled like `release`,
   signed with the local debug keystore, `applicationId` suffix `.test`, app
   label `TaskUtil Test`) so it installs side-by-side with the production app,
   verifies the signature with `apksigner`, and writes
   `release-out/tasks-v<version>-test-android.apk`.

3. **Publish manually:** commit `nix/release.json`, push, tag `v<version>`,
   create the GitHub Release for the tag, and upload `release-out/*` as
   assets. Once the tarball is published, the Nix default package flips to
   the prebuilt `tasks-bin` (fetched from the release); `tasks-src` always
   builds from source. See the Nix package section above.

## Modules

| Module | Plugins | Depends on |
|---|---|---|
| `:core` | Kotlin JVM, serialization | `kotlinx-serialization-json`, `kotlinx-coroutines-core` |
| `:cli` | Kotlin JVM, serialization, application | `:core`, serialization, coroutines |
| `:androidApp` | Android application, Kotlin Android, Compose, serialization | `:core`, Compose BOM, Material 3, lifecycle, activity-compose, DocumentFile, DataStore, WorkManager |

All Kotlin modules target Java/JVM 17. The dev shell runs JDK 21.

## Versions

From `gradle/libs.versions.toml`:

| Component | Version |
|---|---|
| Kotlin | 2.1.0 |
| Android Gradle Plugin | 8.7.3 |
| kotlinx-serialization | 1.7.3 |
| kotlinx-coroutines | 1.9.0 |
| Compose BOM | 2024.12.01 |
| AndroidX Core KTX | 1.15.0 |
| Lifecycle | 2.8.7 |
| Activity Compose | 1.9.3 |
| DocumentFile | 1.0.1 |
| DataStore Preferences | 1.1.1 |
| WorkManager | 2.10.0 |
| JUnit 4 | 4.13.2 |

Android: `compileSdk 35`, `minSdk 26`, `targetSdk 35`, namespace/applicationId
`dev.taskutil.android`, version `1.0.0` (versionCode `10000`).

## Repository layout

```text
.
├── androidApp/          Android app (:androidApp)
├── cli/                 CLI + MCP server (:cli)
├── core/                Shared Kotlin library (:core)
├── docs/                Documentation
├── gradle/              libs.versions.toml (no wrapper)
├── plugin/     Standalone editor plugin
├── scripts/             nix-gradle.sh
├── build.gradle.kts
├── settings.gradle.kts
├── flake.nix, flake.lock
├── gradle.properties
├── README.md
└── tasks                CLI launcher
```

`gradle.properties` sets `-Xmx3g`, UTF-8, AndroidX, non-transitive R classes,
and the official Kotlin code style.

## Tests

| Module | Test command | Files |
|---|---|---|
| `:core` | `:core:test` | `ConfigAndSpacesTest`, `YamlAndInlineCodecTest`, `QueryDslTest`, `VaultTaskServiceTest` |
| `:cli` | `:cli:test` | `McpServerTest` |
| `:androidApp` | `:androidApp:testDebugUnitTest` | `UiLogicTest`, `CalendarSyncPlannerTest`, `QuickCaptureSuggestionsTest` |

## Docs

The documentation lives in `docs/`. The index is in
[README.md](../README.md#documentation); the architecture overview is
[ARCHITECTURE.md](ARCHITECTURE.md). When behavior changes, update the matching
doc (CLI/MCP tables are generated by hand from the code, so check
`McpToolCatalog.kt` and `Main.kt`).
