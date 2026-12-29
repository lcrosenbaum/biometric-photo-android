{
  description = "Reproducible Android build environment for Passbild DE";

  inputs = {
    nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";
  };

  outputs = { self, nixpkgs }:
    let
      system = "x86_64-linux";
      pkgs = import nixpkgs {
        inherit system;
        config = {
          allowUnfree = true;
          android_sdk.accept_license = true;
        };
      };

      androidComposition = pkgs.androidenv.composeAndroidPackages {
        platformVersions = [ "36" ];
        buildToolsVersions = [ "35.0.0" "36.0.0" ];
      };

      androidSdk = androidComposition.androidsdk;
      androidHome = "${androidSdk}/libexec/android-sdk";
      aapt2Path = "${androidHome}/build-tools/36.0.0/aapt2";
    in
    {
      devShells.${system}.default = pkgs.mkShell {
        packages = [
          pkgs.jdk17
          androidSdk
          pkgs.android-tools
        ];

        JAVA_HOME = "${pkgs.jdk17}";
        ANDROID_HOME = androidHome;
        ANDROID_SDK_ROOT = androidHome;
        AAPT2_OVERRIDE = aapt2Path;
        GRADLE_OPTS = "-Dorg.gradle.project.android.aapt2FromMavenOverride=${aapt2Path}";

        shellHook = ''
          if [ ! -x "$AAPT2_OVERRIDE" ]; then
            export AAPT2_OVERRIDE="$ANDROID_HOME/build-tools/35.0.0/aapt2"
            export GRADLE_OPTS="-Dorg.gradle.project.android.aapt2FromMavenOverride=$AAPT2_OVERRIDE"
          fi
          echo "Android dev shell ready"
          echo "  JAVA_HOME=$JAVA_HOME"
          echo "  ANDROID_HOME=$ANDROID_HOME"
          echo "  AAPT2_OVERRIDE=$AAPT2_OVERRIDE"
        '';
      };
    };
}
