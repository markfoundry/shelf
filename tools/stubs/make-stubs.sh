#!/bin/zsh
# Builds and installs no-code stub apps on emulator-5556 so Shelf has a realistic app list.
# Usage:
#   make-stubs.sh install [--user N] [--only-work]   build (cached) and install every row; --only-work: rows marked "work"
#   make-stubs.sh uninstall [--user N]               uninstall exactly the packages in stubs.tsv
# Packages already on the device are skipped on install. Work files go to tmp/stubs/.
set -u
here=${0:A:h}
root=${here:h:h}
sdk=/Users/priyanshu.garg/Library/Android/sdk
bt=$sdk/build-tools/36.0.0
jar=$sdk/platforms/android-35/android.jar
work=$root/tmp/stubs
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
a() { $sdk/platform-tools/adb -s emulator-5556 "$@"; }

name=$(a emu avd name | head -1 | tr -d '\r')
[[ "$name" == "stax_test" ]] || { echo "emulator-5556 is '$name', not stax_test: stopping"; exit 1; }

cmd=${1:-}
shift || true
user=""
onlywork=0
while [[ $# -gt 0 ]]; do
  case $1 in
    --user) user=$2; shift 2 ;;
    --only-work) onlywork=1; shift ;;
    *) echo "unknown option $1"; exit 2 ;;
  esac
done
userargs=()
[[ -n "$user" ]] && userargs=(--user "$user")

rows=("${(@f)$(grep -v '^#' $here/stubs.tsv | grep -v '^[[:space:]]*$')}")

# One of five white foreground shapes, inside the 72 dp safe zone of a 108 dp adaptive icon.
shape() {
  case $(( $1 % 5 )) in
    0) echo 'M54,34a20,20 0,1 1,0 40a20,20 0,1 1,0 -40z' ;;
    1) echo 'M38,38h32v32h-32z' ;;
    2) echo 'M54,34l22,38h-44z' ;;
    3) echo 'M54,32l22,22l-22,22l-22,-22z' ;;
    4) echo 'M54,34a20,20 0,1 1,0 40a20,20 0,1 1,0 -40zM54,44a10,10 0,1 0,0 20a10,10 0,1 0,0 -20z' ;;
  esac
}

build() {
  local i=$1 pkg=$2 label=$3 colour=$4 cat=$5 game=$6 extra=$7
  local d=$work/$pkg
  [[ -f $d/s.apk ]] && return 0
  rm -rf $d && mkdir -p $d/res/values $d/res/drawable $d/res/mipmap-anydpi-v26
  local attrs=""
  [[ "$cat" != "-" ]] && attrs="$attrs android:appCategory=\"$cat\""
  [[ "$game" == "y" ]] && attrs="$attrs android:isGame=\"true\""
  local icon="@mipmap/ic" activity perm=""
  activity='<activity android:name="android.app.Activity" android:exported="true"><intent-filter><action android:name="android.intent.action.MAIN" /><category android:name="android.intent.category.LAUNCHER" /></intent-filter></activity>'
  if [[ "$extra" == "nolauncher" ]]; then
    activity=""
    perm='<uses-permission android:name="android.permission.VIBRATE" />'
  fi
  [[ "$extra" == "legacy" ]] && icon="@drawable/legacy"
  local xlabel=${label//&/&amp;}
  cat > $d/AndroidManifest.xml <<EOF
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$pkg" android:versionCode="1" android:versionName="1">
  <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35" />
  $perm
  <application android:label="$xlabel" android:icon="$icon" android:hasCode="false"$attrs>
    $activity
  </application>
</manifest>
EOF
  echo "<resources><color name=\"bg\">$colour</color></resources>" > $d/res/values/c.xml
  cat > $d/res/drawable/fg.xml <<EOF
<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
  <path android:fillColor="#FFFFFF" android:fillType="evenOdd" android:pathData="$(shape $i)" />
</vector>
EOF
  cat > $d/res/drawable/legacy.xml <<EOF
<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="48dp" android:height="48dp" android:viewportWidth="48" android:viewportHeight="48">
  <path android:fillColor="$colour" android:pathData="M24,4a20,20 0,1 1,0 40a20,20 0,1 1,0 -40z" />
  <path android:fillColor="#FFFFFF" android:pathData="M20,12h8v14h-8z M18,28h12v8h-12z" />
</vector>
EOF
  cat > $d/res/mipmap-anydpi-v26/ic.xml <<EOF
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
  <background android:drawable="@color/bg" />
  <foreground android:drawable="@drawable/fg" />
</adaptive-icon>
EOF
  ( cd $d &&
    $bt/aapt2 compile --dir res -o res.zip &&
    $bt/aapt2 link -I $jar --manifest AndroidManifest.xml -o u.apk res.zip &&
    $bt/zipalign -f 4 u.apk a.apk &&
    $bt/apksigner sign --ks ~/.android/debug.keystore --ks-pass pass:android --out s.apk a.apk ) > $d/build.log 2>&1 \
    || { echo "build failed for $pkg, see $d/build.log"; return 1; }
}

case $cmd in
  install)
    mkdir -p $work
    i=0; ok=0; skipped=0
    for row in $rows; do
      i=$((i + 1))
      f=("${(@s:	:)row}")
      pkg=$f[1]; label=$f[2]; colour=$f[3]; cat=$f[4]; game=$f[5]; extra=$f[6]
      [[ $onlywork -eq 1 && "$extra" != "work" ]] && continue
      if a shell pm path $userargs $pkg 2>/dev/null | grep -q '^package:'; then
        skipped=$((skipped + 1)); continue
      fi
      build $i $pkg "$label" $colour $cat $game $extra || continue
      if a install -r $userargs $work/$pkg/s.apk > /dev/null 2>&1; then ok=$((ok + 1)); else echo "install failed: $pkg"; fi
    done
    echo "installed $ok, skipped $skipped already present"
    ;;
  uninstall)
    n=0
    for row in $rows; do
      pkg=${row%%	*}
      a shell pm path $userargs $pkg 2>/dev/null | grep -q '^package:' || continue
      # Safety: only remove our no-code stubs, never a real app that shares a package name.
      if a shell dumpsys package $pkg | grep -m1 'pkgFlags=' | grep -q 'HAS_CODE'; then
        echo "skipped $pkg: it has code, so it is not a stub"; continue
      fi
      a uninstall $userargs $pkg > /dev/null && n=$((n + 1))
    done
    echo "uninstalled $n"
    ;;
  *)
    echo "usage: make-stubs.sh install|uninstall [--user N] [--only-work]"; exit 2 ;;
esac
