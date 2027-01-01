# What the shell's rights (the same ones Shizuku gives) can do about other apps' caches.
adb() { timeout 90 "$(type -P adb || echo /usr/local/lib/android/sdk/platform-tools/adb)" "$@" < /dev/null; r=$?; [ $r = 124 ] && echo "   [no answer after 90 s: $*]" | cut -c1-120; return $r; }
A=adb; pkgs="com.android.chrome com.google.android.apps.messaging com.google.android.youtube com.android.settings"
size() { $A root >/dev/null; sleep 2; $A wait-for-device; for p in $pkgs; do echo "   $p $($A shell "du -sk /data/data/$p/cache /data/data/$p/files 2>/dev/null" | tr '\n' ' ')"; done; $A unroot >/dev/null; sleep 2; $A wait-for-device; }
fill() { $A root >/dev/null; sleep 2; $A wait-for-device; for p in $pkgs; do $A shell "u=\$(stat -c %u /data/data/$p) && mkdir -p /data/data/$p/cache && dd if=/dev/urandom of=/data/data/$p/cache/junk bs=1M count=30 2>/dev/null && chown \$u:\$u /data/data/$p/cache /data/data/$p/cache/junk && restorecon -R /data/data/$p/cache; mkdir -p /data/data/$p/files; echo keep > /data/data/$p/files/keep; chown \$u:\$u /data/data/$p/files/keep"; done; $A unroot >/dev/null; sleep 2; $A wait-for-device; }
echo "Android $($A shell getprop ro.build.version.release)"; $A shell id
$A shell "dumpsys package com.android.shell" | grep -iE "cache|USAGE_STATS|APP_OPS|DELETE_PACKAGES|FORCE_STOP" | sort -u
$A shell pm help | grep -iE -A3 "cache|clear \[" 
echo "== full"; fill; size
echo "== one app"; time $A shell pm clear --cache-only com.android.chrome; sleep 2; size
echo "== an app that can't be cleared"; $A shell pm clear --cache-only no.such.app; echo "code $?"
echo "== every app"; time $A shell pm trim-caches 999G internal; echo "code $?"; sleep 2; size
echo "== usage"; $A shell appops set com.chimezie.tidy GET_USAGE_STATS allow; $A shell dumpsys diskstats | tail -12 | cut -c1-300
echo "== closed folders"; $A shell "ls /sdcard/Android/data | head; mkdir -p /sdcard/Android/data/gone.app/files && echo x > /sdcard/Android/data/gone.app/files/a && rm -r /sdcard/Android/data/gone.app && echo removed"
echo "== Shizuku"; $A install shizuku.apk; $A shell "monkey -p moe.shizuku.privileged.api 1" >/dev/null 2>&1; sleep 6; P=$($A shell pm path moe.shizuku.privileged.api | head -1 | sed 's/package://;s/base.apk//' | tr -d '\r'); $A shell "ls $P/lib/*"; $A shell "$P/lib/x86_64/libshizuku.so > /data/local/tmp/sz.log 2>&1"; $A shell "tail -5 /data/local/tmp/sz.log"; sleep 3; $A shell "ps -A | grep -i shizuku"
