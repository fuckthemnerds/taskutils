{
  description = "Obsidian TaskForge clone: shared Kotlin core, CLI/MCP server, and native Android app";

  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";
  };

  outputs = { self, nixpkgs }:
    let
      systems = [ "x86_64-linux" "aarch64-linux" ];
      forAllSystems = nixpkgs.lib.genAttrs systems;
    in
    {
      devShells = forAllSystems (system:
        let
          pkgs = import nixpkgs {
            inherit system;
            config = {
              allowUnfree = true;
              android_sdk.accept_license = true;
            };
          };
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
    };
}
