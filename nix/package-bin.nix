{
  lib,
  stdenv,
  fetchurl,
  makeWrapper,
  jdk21,
}: let
  release = builtins.fromJSON (builtins.readFile ./release.json);
  system = stdenv.hostPlatform.system;
  archMap = {
    "x86_64-linux" = "x86_64-linux";
    "aarch64-linux" = "aarch64-linux";
  };
  arch =
    archMap.${system}
      or (throw "tasks-bin: unsupported system ${system}");
  hash =
    if (builtins.hasAttr system release.hashes) && (release.hashes.${system} != "")
    then release.hashes.${system}
    else throw "tasks-bin: no release hash for ${system} in nix/release.json";
in
  stdenv.mkDerivation {
    pname = "tasks-bin";
    version = release.version;

    src = fetchurl {
      url = "https://github.com/fuckthemnerds/tasker/releases/download/v${release.version}/tasks-v${release.version}-${arch}-linux.tar.gz";
      inherit hash;
    };

    sourceRoot = ".";

    nativeBuildInputs = [
      makeWrapper
    ];

    dontConfigure = true;
    dontBuild = true;

    installPhase = ''
      runHook preInstall
      mkdir -p "$out/share/tasks" "$out/bin"
      cp -r bin lib "$out/share/tasks/"
      makeWrapper "$out/share/tasks/bin/tasks" "$out/bin/tasks" \
        --set JAVA_HOME "${jdk21}"
      runHook postInstall
    '';

    meta = {
      description = "TaskUtil CLI & MCP server for Obsidian vault tasks (prebuilt binary)";
      homepage = "https://github.com/fuckthemnerds/tasker";
      mainProgram = "tasks";
      license = lib.licenses.gpl2Plus;
      platforms = builtins.attrNames release.hashes;
      sourceProvenance = with lib.sourceTypes; [binaryNativeCode];
    };
  }
