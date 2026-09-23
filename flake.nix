{
  description = "A basic flake with a shell";
  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixpkgs-unstable";
  inputs.systems.url = "github:nix-systems/default";
  inputs.flake-utils = {
    url = "github:numtide/flake-utils";
    inputs.systems.follows = "systems";
  };

  outputs =
    { nixpkgs, flake-utils, ... }:
    flake-utils.lib.eachDefaultSystem (
      system:
      let
        pkgs = nixpkgs.legacyPackages.${system};
        libraries =
          with pkgs;
          lib.makeLibraryPath [
            libpulseaudio
            libGL
            udev
            flite
            libxrandr
            vulkan-loader
          ];
      in
      {
        formatter = pkgs.nixfmt-tree;
        devShells.default = pkgs.mkShell {
          packages = with pkgs; [
            bashInteractive
            jdk25
            xrandr
            pinact
            zizmor
          ];
          env = {
            SDL_VIDEO_DRIVER = "x11";
          };
          shellHook = ''
            # Keep LWJGL's context API aligned with SDL's X11 backend in this dev shell.
            # An empty value still triggers LWJGL's Wayland detection, so remove it.
            unset WAYLAND_DISPLAY
            export LD_LIBRARY_PATH=$LD_LIBRARY_PATH:${libraries}
          '';
        };
      }
    );
}
