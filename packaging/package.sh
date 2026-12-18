#!/usr/bin/env bash
# Builds ChibiChops with its own Java runtime for the system this runs on (Linux, or Windows from Git Bash),
# as an archive in target/dist. Needs JDK 21 or newer; FFmpeg is not bundled.
set -euo pipefail
cd "$(dirname "$0")/.."

case "$(uname -s)" in
    Linux) system=linux icon=packaging/icon/chibichops.png ;;
    MINGW* | MSYS* | CYGWIN*) system=windows icon=packaging/icon/chibichops.ico ;;
    *) echo "Packaging is only set up for Linux and Windows." >&2; exit 1 ;;
esac

version=$(./mvnw -q -B help:evaluate -Dexpression=project.version -DforceStdout)
./mvnw -q -B clean package -DskipTests dependency:copy-dependencies \
    -DincludeScope=runtime -DoutputDirectory=target/package
cp "target/chibichops-$version.jar" target/package/

jpackage --type app-image --name ChibiChops --app-version "${version%-SNAPSHOT}" \
    --input target/package --main-jar "chibichops-$version.jar" --main-class com.chibichops.Main \
    --icon "$icon" --dest target/dist \
    --add-modules java.base,java.desktop,java.logging,java.scripting,jdk.jfr,jdk.unsupported \
    --jlink-options "--strip-debug --no-man-pages --no-header-files --strip-native-commands" \
    --java-options --enable-native-access=ALL-UNNAMED

archive="target/dist/ChibiChops-$version-$system-x64"
if [ "$system" = linux ]; then
    install -m 755 packaging/linux/install.sh target/dist/ChibiChops/install.sh
    tar -C target/dist -czf "$archive.tar.gz" ChibiChops
    echo "$archive.tar.gz"
else
    jar --create --no-manifest --file "$archive.zip" -C target/dist ChibiChops
    echo "$archive.zip"
fi
