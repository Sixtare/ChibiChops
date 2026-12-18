#!/bin/sh
# Installs ChibiChops for the current user, with a menu entry and its icon.
#   ./install.sh              install or update
#   ./install.sh --uninstall  remove
set -eu

source=$(cd "$(dirname "$0")" && pwd)
data=${XDG_DATA_HOME:-$HOME/.local/share}
target=$data/chibichops
entry=$data/applications/chibichops.desktop

# Only ever deletes a folder that holds a ChibiChops installation.
remove_installation() {
    if [ -x "$target/bin/ChibiChops" ]; then
        rm -rf "$target"
    elif [ -e "$target" ]; then
        echo "$target exists and is not a ChibiChops installation; leaving it alone." >&2
        exit 1
    fi
}

if [ "${1:-}" = "--uninstall" ]; then
    remove_installation
    rm -f "$entry"
    echo "ChibiChops was removed."
    exit 0
fi

if [ "$source" != "$target" ]; then
    remove_installation
    mkdir -p "$data"
    cp -R "$source" "$target"
fi

mkdir -p "$data/applications"
cat > "$entry" <<ENTRY
[Desktop Entry]
Type=Application
Name=ChibiChops
Comment=Trim, convert and compress videos
Exec="$target/bin/ChibiChops"
Icon=$target/lib/ChibiChops.png
Categories=AudioVideo;Video;
Terminal=false
StartupWMClass=com.chibichops.ChibiChopsApp
ENTRY
echo "ChibiChops was installed in $target and added to your application menu."
