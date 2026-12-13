#!/system/bin/sh
# mikirSU service.d: tandai boot sukses dan jalankan penjaga tombol
D=/data/adb/mikirsu
(
  while [ "$(getprop sys.boot_completed)" != "1" ]; do sleep 3; done
  sleep 40
  echo 0 > "$D/boot_count"
) >/dev/null 2>&1 &
sh "$D/keyguard.sh" start >/dev/null 2>&1
exit 0
