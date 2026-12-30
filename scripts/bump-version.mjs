#!/usr/bin/env node
// Bump the single release version everywhere it lives:
//   - androidApp/build.gradle.kts (versionName + versionCode)
//   - plugin/manifest.json (version)
//   - nix/release.json (version; per-system hashes are cleared - the new
//     version has no published tarballs yet, scripts/build-release.mjs
//     fills them in)
//
// Usage: node scripts/bump-version.mjs <semver> <versionCode>
import fs from "node:fs";
import path from "node:path";

const [version, versionCode] = process.argv.slice(2);
if (
  !version ||
  !/^\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?$/.test(version) ||
  !versionCode ||
  !/^\d+$/.test(versionCode)
) {
  console.error("Usage: node scripts/bump-version.mjs <semver> <versionCode>");
  process.exit(1);
}

const root = path.resolve(import.meta.dirname, "..");

// --- Android versionName/versionCode ---
const gradlePath = path.join(root, "androidApp/build.gradle.kts");
const gradleText = fs.readFileSync(gradlePath, "utf8");
if (
  !/\bversionName\s*=\s*"[^"]+"/.test(gradleText) ||
  !/\bversionCode\s*=\s*\d+/.test(gradleText)
) {
  console.error("Failed to update versionName/versionCode in androidApp/build.gradle.kts");
  process.exit(1);
}
let updatedGradle = gradleText.replace(
  /(\bversionName\s*=\s*)"[^"]+"/,
  `$1"${version}"`,
);
updatedGradle = updatedGradle.replace(
  /(\bversionCode\s*=\s*)\d+/,
  `$1${versionCode}`,
);
fs.writeFileSync(gradlePath, updatedGradle);

// --- Editor plugin manifest ---
const manifestPath = path.join(root, "plugin/manifest.json");
const manifest = JSON.parse(fs.readFileSync(manifestPath, "utf8"));
manifest.version = version;
fs.writeFileSync(manifestPath, `${JSON.stringify(manifest, null, 2)}\n`);

// --- Core APP_VERSION ---
const configMgrPath = path.join(root, "core/src/main/kotlin/dev/taskutil/core/config/VaultConfigManager.kt");
const configMgrText = fs.readFileSync(configMgrPath, "utf8");
if (!/\bAPP_VERSION\s*=\s*"[^"]+"/.test(configMgrText)) {
  console.error("Failed to update APP_VERSION in VaultConfigManager.kt");
  process.exit(1);
}
fs.writeFileSync(
  configMgrPath,
  configMgrText.replace(/(\bAPP_VERSION\s*=\s*)"[^"]+"/, `$1"${version}"`),
);

// --- Nix release manifest ---
const releasePath = path.join(root, "nix/release.json");
const release = JSON.parse(fs.readFileSync(releasePath, "utf8"));
const hadHashes = Object.keys(release.hashes ?? {}).length > 0;
release.version = version;
release.hashes = {};
fs.writeFileSync(releasePath, `${JSON.stringify(release, null, 2)}\n`);
if (hadHashes) {
  console.log("Note: cleared existing nix/release.json hashes (previous version's tarballs).");
}

console.log(
  `Updated version to ${version} (versionCode ${versionCode}) in androidApp/build.gradle.kts, plugin/manifest.json, and nix/release.json`,
);
