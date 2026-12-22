#!/system/bin/sh
# mikirSU service.d: tandai boot sukses, jalankan penjaga tombol & SusFS guard LKM
D=/data/adb/mikirsu
(
  while [ "$(getprop sys.boot_completed)" != "1" ]; do sleep 3; done
  sleep 40
  echo 0 > "$D/boot_count"
) >/dev/null 2>&1 &
if [ -f "$D/susfs_guard_lkm.ko" ] && [ -f "$D/susfs.sh" ]; then
  sh "$D/susfs.sh" start >/dev/null 2>&1
fi
sh "$D/keyguard.sh" start >/dev/null 2>&1
exit 0
