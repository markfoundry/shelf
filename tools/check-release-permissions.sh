#!/bin/zsh
# Checks the release APK asks for exactly the three permissions of the plan, and nothing else.
# Usage: tools/check-release-permissions.sh [path/to.apk]   (default: the assembleRelease output)
set -u
root=${0:A:h:h}
apk=${1:-$root/app/build/outputs/apk/release/app-release.apk}
aapt2=/Users/priyanshu.garg/Library/Android/sdk/build-tools/36.0.0/aapt2
[[ -f "$apk" ]] || { echo "FAIL: no APK at $apk"; exit 1; }
got=$("$aapt2" dump permissions "$apk" | sed -n "s/^uses-permission: name='\([^']*\)'.*/\1/p" | sort)
want=$(printf '%s\n' android.permission.PACKAGE_USAGE_STATS android.permission.QUERY_ALL_PACKAGES android.permission.REQUEST_DELETE_PACKAGES | sort)
if [[ "$got" == "$want" ]]; then
  echo "OK: $apk asks for exactly:"
  echo "$got"
else
  echo "FAIL: permissions differ"
  echo "want:"; echo "$want"
  echo "got:"; echo "$got"
  exit 1
fi
