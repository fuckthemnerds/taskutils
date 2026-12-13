{
  description = "Obsidian TaskForge clone: shared Kotlin core, CLI/MCP server, and native Android app";

  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";
  };

  outputs = { self, nixpkgs }:
    let
      systems = [ "x86_64-linux" "aarch64-linux" ];
      forAllSystems = nixpkgs.lib.genAttrs systems;

      withAndroidConfig = {
        allowUnfree = true;
        android_sdk.accept_license = true;
      };

      pkgsFor = system: import nixpkgs {
        inherit system;
        config = withAndroidConfig;
      };

      # Gradle dependency resolution for the CLI build, vendored as a
      # plain Maven-layout directory (jars/poms/module metadata only, no
      # Gradle cache metadata), so the package build is fully offline.
      # It is a fixed-output derivation: built once with network access,
      # then pinned by hash. If dependencies change, rebuild with a fake
      # hash and copy the hash Nix reports into `depsHash` below.
      tasksDeps = system:
        let
          pkgs = pkgsFor system;
          depsHash = "sha256-CCidswC/Uo0fn/cIg2BSvLRhj9MRkE+Bl9h6jAEfAn0=";
        in
        pkgs.stdenvNoCC.mkDerivation {
          name = "tasks-gradle-deps";
          src = self;
          outputHashMode = "recursive";
          outputHashAlgo = "sha256";
          outputHash = depsHash;

          nativeBuildInputs = [ pkgs.gradle pkgs.jdk21 ];

          buildPhase = ''
            export HOME="$TMPDIR/home"
            mkdir -p "$HOME"
            export GRADLE_USER_HOME="$HOME/.gradle"
            export JAVA_HOME="${pkgs.jdk21}"

            # Populate the Gradle cache (plugins + :core/:cli dependencies).
            # --configure-on-demand keeps the Android app out of this build:
            # no Android SDK needed for the CLI.
            # Maven Central rate-limits (429) under Gradle's parallel
            # downloads, so: serialize downloads (--max-workers=1), consult
            # Google's Maven Central mirror before repo.maven.apache.org,
            # and retry with a purged metadata cache (Gradle otherwise
            # caches a 429 as "module not found"). Downloaded jars persist
            # in GRADLE_USER_HOME across attempts, so retries make progress.
            # The `timeout` wrapper is load-bearing: without it, plugin
            # resolution inside the Nix sandbox silently concludes every
            # repository is "not found" (single-use daemon fork quirk;
            # bisected empirically — with timeout it resolves normally).
            cat > "$TMPDIR/mirror-init.gradle" <<'EOF'
            beforeSettings { settings ->
                settings.pluginManagement {
                    repositories { maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2") } }
                    // Resolve plugins straight from their implementation modules
                    // on Maven Central / Google Maven instead of the Gradle
                    // Plugin Portal marker artifacts (avoids portal rate limits).
                    resolutionStrategy {
                        eachPlugin {
                            def id = requested.id.id
                            def v = requested.version
                            if (id == "org.jetbrains.kotlin.jvm") useModule("org.jetbrains.kotlin:kotlin-gradle-plugin:$v")
                            if (id == "org.jetbrains.kotlin.android") useModule("org.jetbrains.kotlin:kotlin-gradle-plugin:$v")
                            if (id == "org.jetbrains.kotlin.plugin.compose") useModule("org.jetbrains.kotlin:compose-compiler-gradle-plugin:$v")
                            if (id == "org.jetbrains.kotlin.plugin.serialization") useModule("org.jetbrains.kotlin:kotlin-serialization:$v")
                            if (id == "com.android.application") useModule("com.android.tools.build:gradle:$v")
                        }
                    }
                }
                settings.dependencyResolutionManagement { repositories { maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2") } } }
            }
            EOF

            attempt=1
            until timeout 900 gradle --no-daemon --max-workers=1 -I "$TMPDIR/mirror-init.gradle" --configure-on-demand :cli:installDist; do
              attempt=$((attempt+1))
              if [ "$attempt" -gt 8 ]; then
                echo "gradle failed after $((attempt-1)) attempts"
                exit 1
              fi
              rm -rf "$GRADLE_USER_HOME"/caches/modules-2/metadata-*
              echo "gradle attempt $((attempt-1)) failed (429?), sleeping 45s before retry"
              sleep 45
            done

            # Convert the cache to Maven repository layout:
            # <group>/<artifact>/<version>/<file>
            cache="$GRADLE_USER_HOME/caches/modules-2/files-2.1"
            mkdir -p "$out"
            find "$cache" -mindepth 5 -maxdepth 5 -type f | while IFS= read -r file; do
              rel="''${file#$cache/}"
              group="''${rel%%/*}"; rest="''${rel#*/}"
              artifact="''${rest%%/*}"; rest="''${rest#*/}"
              version="''${rest%%/*}"; filename="''${rel##*/}"
              dest="$out/$(printf '%s' "$group" | tr '.' '/')/$artifact/$version"
              mkdir -p "$dest"
              cp "$file" "$dest/$filename"
            done
          '';

          installPhase = "true";
        };

      # Init script that puts the vendored repository first for both
      # plugin resolution and dependency resolution (beforeSettings runs
      # before settings.gradle.kts appends google()/mavenCentral()).
      vendorInit = pkgs: pkgs.writeText "tasks-vendor-init.gradle" ''
        def m2 = System.getenv("TASKS_VENDOR_M2")
        beforeSettings { settings ->
            settings.pluginManagement {
                repositories { maven { url = uri(m2) } }
                // The vendored repo holds plugin implementation modules, not
                // marker artifacts (the deps FOD resolves plugins straight to
                // impl modules), so map plugin ids the same way here.
                resolutionStrategy {
                    eachPlugin {
                        def id = requested.id.id
                        def v = requested.version
                        if (id == "org.jetbrains.kotlin.jvm") useModule("org.jetbrains.kotlin:kotlin-gradle-plugin:$v")
                        if (id == "org.jetbrains.kotlin.android") useModule("org.jetbrains.kotlin:kotlin-gradle-plugin:$v")
                        if (id == "org.jetbrains.kotlin.plugin.compose") useModule("org.jetbrains.kotlin:compose-compiler-gradle-plugin:$v")
                        if (id == "org.jetbrains.kotlin.plugin.serialization") useModule("org.jetbrains.kotlin:kotlin-serialization:$v")
                        if (id == "com.android.application") useModule("com.android.tools.build:gradle:$v")
                    }
                }
            }
            settings.dependencyResolutionManagement { repositories { maven { url = uri(m2) } } }
        }
      '';

      tasksPackage = system:
        let
          pkgs = pkgsFor system;
        in
        pkgs.stdenvNoCC.mkDerivation (finalAttrs: {
          pname = "tasks";
          version = builtins.substring 0 7 (self.rev or "unknown");

          src = self;

          nativeBuildInputs = [ pkgs.gradle pkgs.jdk21 pkgs.makeWrapper ];

          buildPhase = ''
            export HOME="$TMPDIR/home"
            mkdir -p "$HOME"
            export GRADLE_USER_HOME="$TMPDIR/gradle-home"
            export JAVA_HOME="${pkgs.jdk21}"
            export TASKS_VENDOR_M2="${tasksDeps system}"

            timeout 600 gradle --offline --configure-on-demand \
              -I ${vendorInit pkgs} :cli:installDist
          '';

          installPhase = ''
            mkdir -p "$out/share/tasks" "$out/bin"
            cp -r cli/build/install/tasks/. "$out/share/tasks/"
            makeWrapper "$out/share/tasks/bin/tasks" "$out/bin/tasks" \
              --set JAVA_HOME "${pkgs.jdk21}"
          '';

          meta = {
            description = "TaskUtil CLI & MCP server for Obsidian vault tasks";
            mainProgram = "tasks";
            license = pkgs.lib.licenses.gpl2Plus;
          };
        });

      # Prebuilt release fallback (mirrors rsvp-reader): once
      # scripts/build-release.mjs has built a tarball and written its hash
      # into nix/release.json, the default package fetches that tarball
      # from the GitHub Release instead of building from source. Empty
      # hashes (initial state, and right after a version bump) mean
      # "build from source"; tasks-src always builds from source and is
      # what the release build itself uses.
      release = builtins.fromJSON (builtins.readFile ./nix/release.json);
      hasPrebuilt = system:
        (builtins.hasAttr system release.hashes) && (release.hashes.${system} != "");
    in
    {
      devShells = forAllSystems (system:
        let
          pkgs = pkgsFor system;
          androidComposition = pkgs.androidenv.composeAndroidPackages {
            platformVersions = [ "35" ];
            buildToolsVersions = [ "35.0.0" ];
          };
          androidSdk = androidComposition.androidsdk;
          sdkRoot = "${androidSdk}/libexec/android-sdk";
          aapt2Override = "${sdkRoot}/build-tools/35.0.0/aapt2";
        in
        {
          default = pkgs.mkShell {
            packages = [
              pkgs.jdk21
              pkgs.gradle
              pkgs.android-tools
              androidSdk
            ];

            shellHook = ''
              export JAVA_HOME="${pkgs.jdk21}"
              export ANDROID_HOME="${sdkRoot}"
              export ANDROID_SDK_ROOT="${sdkRoot}"
              export AAPT2_OVERRIDE="${aapt2Override}"
              export PATH="$ANDROID_HOME/platform-tools:$PATH"
            '';
          };
        });

      packages = forAllSystems (system:
        {
          tasks-src = tasksPackage system;
        }
        // nixpkgs.lib.optionalAttrs (hasPrebuilt system) {
          tasks-bin = (pkgsFor system).callPackage ./nix/package-bin.nix {};
        }
        // {
          tasks =
            if hasPrebuilt system
            then self.packages.${system}.tasks-bin
            else tasksPackage system;
          default = self.packages.${system}.tasks;
        });

      apps = forAllSystems (system: {
        default = {
          type = "app";
          program = "${self.packages.${system}.default}/bin/tasks";
        };
      });
    };
}
