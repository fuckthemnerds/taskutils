#!/usr/bin/env node
// Build release assets locally: Linux CLI tarball (+ nix/release.json hash)
// and signed Android APK, plus SHA256SUMS.txt. Output: release-out/.
// Upload release-out/* to a GitHub Release for tag v<version> manually.
//
// Usage:
//   node scripts/build-release.mjs              # Linux + Android
//   node scripts/build-release.mjs --linux      # Linux only (no Android SDK needed)
//   node scripts/build-release.mjs --android    # Android only (re-execs in nix develop)
//
// Android signing (build fails without these):
//   ANDROID_KEYSTORE_PATH=/path/to/release.keystore   (or ANDROID_KEYSTORE_BASE64)
//   ANDROID_KEYSTORE_PASSWORD=...  ANDROID_KEY_ALIAS=...
//   ANDROID_KEY_PASSWORD=...       (optional; defaults to the keystore password)
import { spawnSync } from "node:child_process";
import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";

const root = path.resolve(import.meta.dirname, "..");
const outDir = path.join(root, "release-out");
const args = process.argv.slice(2);
if (args.includes("--help") || args.includes("-h")) {
  console.log("Usage: node scripts/build-release.mjs [--linux|--android]");
  process.exit(0);
}
const wantLinux = !args.includes("--android");
const wantAndroid = !args.includes("--linux");

// Store copies are read-only; a leftover stage dir from a crashed run
// cannot be removed until permissions are loosened first.
const rmStage = (dir) => {
  if (fs.existsSync(dir)) {
    spawnSync("chmod", ["-R", "u+w", dir], { cwd: root });
    fs.rmSync(dir, { recursive: true, force: true });
  }
};

const run = (cmd, cmdArgs, opts = {}) => {
  const res = spawnSync(cmd, cmdArgs, { cwd: root, stdio: "inherit", ...opts });
  if (res.status !== 0) {
    console.error(`Command failed: ${cmd} ${cmdArgs.join(" ")}`);
    process.exit(res.status ?? 1);
  }
};
// --- version gate (single version everywhere; see bump-version.mjs) ---
const gradleText = fs.readFileSync(path.join(root, "androidApp/build.gradle.kts"), "utf8");
const version = gradleText.match(/\bversionName\s*=\s*"([^"]+)"/)?.[1];
if (!version) {
  console.error("Could not read versionName from androidApp/build.gradle.kts");
  process.exit(1);
}
const checkEq = (label, val) => {
  if (val !== version) {
    console.error(`Version mismatch: androidApp versionName (${version}) != ${label} (${val})`);
    process.exit(1);
  }
};
const manifest = JSON.parse(fs.readFileSync(path.join(root, "plugin/manifest.json"), "utf8"));
checkEq("plugin/manifest.json", manifest.version);
const releasePath = path.join(root, "nix/release.json");
const releaseJson = JSON.parse(fs.readFileSync(releasePath, "utf8"));
checkEq("nix/release.json", releaseJson.version);
console.log(`Building release assets for tasks v${version}`);

fs.mkdirSync(outDir, { recursive: true });
const assets = [];

// --- Linux CLI tarball + nix/release.json ---
if (wantLinux) {
  const arch =
    process.arch === "x64" ? "x86_64" : process.arch === "arm64" ? "aarch64" : process.arch;
  const system = `${arch}-linux`;

  // Build from source (tasks-src), never the prebuilt -bin package: the
  // tarball being produced here does not exist upstream yet.
  const resultLink = path.join(outDir, ".result-tasks");
  run("nix", ["build", ".#tasks-src", "--out-link", resultLink]);

  const stage = path.join(outDir, ".stage-linux");
  rmStage(stage);
  fs.mkdirSync(path.join(stage, "bin"), { recursive: true });
  const dist = path.join(resultLink, "share/tasks");
  fs.copyFileSync(path.join(dist, "bin/tasks"), path.join(stage, "bin/tasks"));
  fs.chmodSync(path.join(stage, "bin/tasks"), 0o755);
  fs.cpSync(path.join(dist, "lib"), path.join(stage, "lib"), { recursive: true });
  fs.rmSync(resultLink, { force: true });
  // Store copies are read-only; make the stage writable so it can be
  // tarred cleanly and removed afterwards.
  run("chmod", ["-R", "u+w", stage]);

  const tarball = `tasks-v${version}-${system}.tar.gz`;
  run("tar", ["-czf", path.join(outDir, tarball), "-C", stage, "."]);
  rmStage(stage);
  assets.push(tarball);

  const bytes = fs.readFileSync(path.join(outDir, tarball));
  const sri = `sha256-${crypto.createHash("sha256").update(bytes).digest("base64")}`;
  releaseJson.hashes = { ...(releaseJson.hashes ?? {}), [system]: sri };
  fs.writeFileSync(releasePath, `${JSON.stringify(releaseJson, null, 2)}\n`);
  console.log(`Linux tarball: ${tarball}`);
  console.log(`Nix SRI hash:  ${sri} (written to nix/release.json - commit it)`);
}

// --- Android APK (signed) ---
if (wantAndroid) {
  if (!process.env.ANDROID_HOME) {
    if (process.env.TASKS_RELEASE_IN_NIX) {
      console.error("ANDROID_HOME is still unset inside nix develop - Android SDK env is broken");
      process.exit(1);
    }
    console.log("ANDROID_HOME unset - re-running inside `nix develop` for the Android SDK...");
    run("nix", ["develop", "--command", "node", "scripts/build-release.mjs", "--android"], {
      env: { ...process.env, TASKS_RELEASE_IN_NIX: "1" },
    });
    process.exit(0);
  }

  // Signing is mandatory for a publishable APK; fail loudly instead of
  // silently shipping an unsigned artifact (check before building).
  const keystorePath = process.env.ANDROID_KEYSTORE_PATH;
  const keystoreBase64 = process.env.ANDROID_KEYSTORE_BASE64;
  const ksPassword = process.env.ANDROID_KEYSTORE_PASSWORD;
  const keyAlias = process.env.ANDROID_KEY_ALIAS;
  if ((!keystorePath && !keystoreBase64) || !ksPassword || !keyAlias) {
    console.error(
      "Android signing env incomplete. Set ANDROID_KEYSTORE_PATH (or ANDROID_KEYSTORE_BASE64), " +
        "ANDROID_KEYSTORE_PASSWORD and ANDROID_KEY_ALIAS (ANDROID_KEY_PASSWORD optional).",
    );
    process.exit(1);
  }
  let ksPath = keystorePath;
  if (!ksPath) {
    ksPath = path.join(outDir, ".release.keystore");
    fs.writeFileSync(ksPath, Buffer.from(keystoreBase64, "base64"), { mode: 0o600 });
  }

  // --no-daemon: a long-lived Gradle daemon freezes the environment it was
  // started with, so it would not see the signing env vars.
  // Retry up to 3x: Gradle/Maven occasionally rate-limits (HTTP 429) cold builds.
  let built = false;
  try {
    for (let attempt = 1; attempt <= 3 && !built; attempt++) {
      console.log(`Android APK build attempt ${attempt}/3`);
      const res = spawnSync(
        "bash",
        ["scripts/nix-gradle.sh", "--no-daemon", ":androidApp:assembleRelease"],
        {
          cwd: root,
          stdio: "inherit",
          env: { ...process.env, ANDROID_KEYSTORE_PATH: ksPath },
        },
      );
      if (res.status === 0) {
        built = true;
      } else if (attempt < 3) {
        console.log("Build failed (possible Maven/Gradle 429 rate limit); retrying in 20s...");
        spawnSync("sleep", ["20"]);
      }
    }
  } finally {
    if (!keystorePath) fs.rmSync(ksPath, { force: true });
  }
  if (!built) {
    console.error("Android APK build failed after 3 attempts");
    process.exit(1);
  }

  const apkDir = path.join(root, "androidApp/build/outputs/apk/release");
  const findApks = (dir) =>
    fs.existsSync(dir)
      ? fs.readdirSync(dir, { withFileTypes: true }).flatMap((e) =>
          e.isDirectory()
            ? findApks(path.join(dir, e.name))
            : e.name.endsWith(".apk")
              ? [path.join(dir, e.name)]
              : [],
        )
      : [];
  const rawApk = findApks(apkDir).sort()[0];
  if (!rawApk) {
    console.error(`No APK found under ${apkDir}`);
    process.exit(1);
  }
  console.log(`Built APK: ${path.relative(root, rawApk)}`);

  const buildToolsRoot = path.join(process.env.ANDROID_HOME, "build-tools");
  const buildTools = fs.readdirSync(buildToolsRoot).sort().at(-1);
  const apksigner = path.join(buildToolsRoot, buildTools, "apksigner");
  if (!fs.existsSync(apksigner)) {
    console.error(`Missing Android build tool: ${apksigner}`);
    process.exit(1);
  }

  const outApk = `tasks-v${version}-android.apk`;
  fs.copyFileSync(rawApk, path.join(outDir, outApk));
  // Verify the Gradle signing config actually signed it; an unsigned APK
  // must never reach release-out/.
  run(apksigner, ["verify", "--print-certs", path.join(outDir, outApk)]);
  assets.push(outApk);
  console.log(`Android APK: ${outApk}`);
}

// --- checksums over built assets plus any already in release-out/ ---
// (a --linux/--android-only run must not drop the other asset's line)
const assetPattern = /^tasks-v[^-]+-(x86_64-linux\.tar\.gz|aarch64-linux\.tar\.gz|android\.apk)$/;
for (const f of fs.readdirSync(outDir)) {
  if (assetPattern.test(f) && !assets.includes(f)) assets.push(f);
}
if (assets.length > 0) {
  const sums = assets
    .slice()
    .sort()
    .map((name) => {
      const hex = crypto
        .createHash("sha256")
        .update(fs.readFileSync(path.join(outDir, name)))
        .digest("hex");
      return `${hex}  ${name}`;
    })
    .join("\n");
  fs.writeFileSync(path.join(outDir, "SHA256SUMS.txt"), `${sums}\n`);
}

console.log(`\nDone. Assets in release-out/:`);
for (const f of fs.readdirSync(outDir).sort()) {
  if (!f.startsWith(".")) console.log(`  release-out/${f}`);
}
console.log(
  `\nNext: commit nix/release.json, push main + tag v${version}, then create the ` +
    `GitHub Release for v${version} and upload release-out/* as assets.`,
);
