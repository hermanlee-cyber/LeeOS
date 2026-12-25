#!/bin/bash
# Local AOSP SOURCE preparation only. No device commands. Requires an r37 checkout.
set -euo pipefail
root=$(cd "$(dirname "$0")" && pwd)
target=$(cd "${1:?Pass existing verified Android 12.1 r37 source checkout}" && pwd)
[[ -f "$target/build/make/core/version_defaults.mk" && -d "$target/.repo" ]]
grep -q 'PLATFORM_SECURITY_PATCH := 2025-03-05' "$target/build/make/core/version_defaults.mk"
[[ ! -e "$target/device/lee/rokid" ]] || { echo 'Existing LeeOS product, refusing overwrite'; exit 2; }
patch="$root/patches/0001-leeos-default-home.patch"
# Confirm exact patch before making any changes.
git -C "$target/packages/modules/Permission" apply --check "$patch"
mkdir -p "$target/device/lee"; cp -R "$root/device/lee/rokid" "$target/device/lee/rokid"
git -C "$target/packages/modules/Permission" apply "$patch"
echo 'LeeOS source overlay prepared; no build or device operation executed.'
