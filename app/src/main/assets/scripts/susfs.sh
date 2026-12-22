#!/system/bin/sh
# mikirSU: muat/lepas guard LKM SusFS (KernelSU Next v2.3.0) lewat ksud insmod.
# Guard LKM wajib diinsmod dengan resolver simbol (ksud insmod), bukan insmod biasa.
D=/data/adb/mikirsu
KO=$D/susfs_guard_lkm.ko
KSUD=/data/adb/ksud

is_active() { [ -d /sys/module/susfs_guard_lkm ]; }

case "$1" in
  status)
    if is_active; then echo active; exit 0; else echo inactive; exit 1; fi ;;
  start)
    is_active && exit 0
    [ -f "$KO" ] || exit 2
    [ -x "$KSUD" ] || exit 3
    chmod 644 "$KO" 2>/dev/null
    "$KSUD" insmod "$KO" >/dev/null 2>&1
    sleep 1
    if is_active; then exit 0; else exit 1; fi ;;
  stop)
    is_active || { rm -f "$KO"; exit 0; }
    /system/bin/rmmod susfs_guard_lkm 2>/dev/null || /data/adb/ksu/bin/busybox rmmod susfs_guard_lkm 2>/dev/null
    sleep 1
    if is_active; then exit 1; else rm -f "$KO"; exit 0; fi ;;
  *)
    echo "usage: $0 {status|start|stop}" >&2; exit 64 ;;
esac
