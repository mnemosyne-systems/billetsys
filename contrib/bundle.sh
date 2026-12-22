#!/bin/sh
# Packs the native binary (make native) into
# target/billetsys-<version>-linux-<arch>.tar.gz, laid out for /opt/billetsys.
set -eu
root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
cd "$root"

set -- target/billetsys-*-runner
if [ "$#" -ne 1 ] || [ ! -f "$1" ]; then
  echo "bundle: build the native binary first (make native)" >&2
  exit 1
fi
version=${1#target/billetsys-}
version=${version%-runner}
arch=$(uname -m)
name=billetsys-$version-linux-$arch
out=target/$name

rm -rf "$out" "$out.tar.gz"
mkdir -p "$out/bin"
cp "$1" "$out/bin/billetsys"
# JDK libraries for AWT (PDF reports), loaded from beside the binary.
for lib in target/*.so; do
  if [ -f "$lib" ]; then
    cp "$lib" "$out/bin/"
  fi
done
chmod 755 "$out/bin/billetsys"
cp LICENSE README.md "$out/"

tar --owner=0 --group=0 --numeric-owner -C target -czf "$out.tar.gz" "$name"
echo "$out.tar.gz"
