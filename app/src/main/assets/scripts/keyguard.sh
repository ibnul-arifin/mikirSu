#!/system/bin/sh
# mikirSU penjaga tombol darurat (jalan di kernel, tetap hidup walau UI hang)
#  - Tahan Power N detik                -> reboot paksa
#  - Tahan Vol Atas + Vol Bawah N detik -> reboot ke recovery
#  - Tahan Vol Atas + Power N detik     -> reboot ke recovery
D=/data/adb/mikirsu
CFG=$D/config
PIDF=$D/keyguard.pid
cfg() { v=$(grep "^$1=" "$CFG" 2>/dev/null | cut -d= -f2); [ -n "$v" ] && echo "$v" || echo "$2"; }

case "$1" in
  stop)
    [ -f "$PIDF" ] && kill "$(cat "$PIDF")" 2>/dev/null
    rm -f "$PIDF"
    exit 0 ;;
  start)
    if [ -f "$PIDF" ] && kill -0 "$(cat "$PIDF")" 2>/dev/null; then exit 0; fi
    nohup sh "$0" run >/dev/null 2>&1 &
    exit 0 ;;
esac

echo $$ > "$PIDF"

act_force() {
  sync
  reboot -f 2>/dev/null
  sleep 4
  echo 1 > /proc/sys/kernel/sysrq
  echo b > /proc/sysrq-trigger
}
act_rec() {
  sync
  reboot recovery 2>/dev/null
  sleep 5
  setprop sys.powerctl reboot,recovery 2>/dev/null
  sleep 4
  echo 1 > /proc/sys/kernel/sysrq
  echo b > /proc/sysrq-trigger
}

P=0; KU=0; KD=0; TP=0
arm() {
  [ "$TP" != 0 ] && kill "$TP" 2>/dev/null
  TP=0
  FS=$(cfg key_force_sec 8)
  RS=$(cfg key_rec_sec 5)
  REC=$(cfg key_rec 1)
  FRC=$(cfg key_force 1)
  if [ "$REC" = 1 ] && [ "$KU" = 1 ] && { [ "$KD" = 1 ] || [ "$P" = 1 ]; }; then
    ( sleep "$RS"; act_rec ) &
    TP=$!
  elif [ "$FRC" = 1 ] && [ "$P" = 1 ] && [ "$KU" = 0 ] && [ "$KD" = 0 ]; then
    ( sleep "$FS"; act_force ) &
    TP=$!
  fi
}

getevent -l 2>/dev/null | while read -r _ t c v; do
  [ "$t" = "EV_KEY" ] || continue
  [ "$v" = "REPEAT" ] && continue
  case "$c:$v" in
    KEY_POWER:DOWN) P=1 ;;
    KEY_POWER:UP) P=0 ;;
    KEY_VOLUMEUP:DOWN) KU=1 ;;
    KEY_VOLUMEUP:UP) KU=0 ;;
    KEY_VOLUMEDOWN:DOWN) KD=1 ;;
    KEY_VOLUMEDOWN:UP) KD=0 ;;
    *) continue ;;
  esac
  arm
done
