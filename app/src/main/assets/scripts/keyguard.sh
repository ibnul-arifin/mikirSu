#!/system/bin/sh
# mikirSU penjaga tombol darurat bawaan (jalan di kernel, tetap hidup walau UI hang)
#  - Tahan Power 8 detik                      -> reboot paksa
#  - Tahan Vol Atas + Vol Bawah 5 detik       -> reboot ke recovery
#  - Tahan Vol Atas + Power 5 detik           -> reboot ke recovery
D=/data/adb/mikirsu
PIDF=$D/keyguard.pid
FORCE_SEC=8
REC_SEC=5

# Cari proses "sh <path>/keyguard.sh run" aktif. Satu kali `ps` saja; jangan baca
# /proc satu per satu karena fork mahal dan start/stop jadi lambat.
guard_pids() {
  ps -A -o PID,PPID,ARGS 2>/dev/null | while read -r pid ppid args; do
    case "$args" in
      "sh "*"keyguard.sh run"|"sh "*"keyguard.sh run "*) printf '%s\n' "$pid" ;;
    esac
  done
}

case "$1" in
  stop)
    # Hentikan semua instance lama (termasuk sisa versi sebelumnya) beserta turunannya:
    # getevent, subshell pipeline, dan timbol reboot (sleep/act_*).
    PIDS=$(guard_pids)
    if [ -n "$PIDS" ]; then
      # ratakan daftar jadi satu baris berspasi agar cocok dengan pola " $ppid "
      KILL=""
      for p in $PIDS; do KILL="$KILL $p"; done
      LIST=$(ps -A -o PID,PPID,ARGS 2>/dev/null)
      i=0
      while [ "$i" -lt 4 ]; do
        i=$((i+1))
        ADD=""
        while read -r pid ppid args; do
          [ -n "$ppid" ] || continue
          case " $KILL " in
            *" $ppid "*) case " $KILL " in *" $pid "*) ;; *) ADD="$ADD $pid" ;; esac ;;
          esac
        done <<EOF
$LIST
EOF
        [ -n "$ADD" ] || break
        KILL="$KILL$ADD"
      done
      for p in $KILL; do kill "$p" 2>/dev/null; done
    fi
    rm -f "$PIDF"
    exit 0 ;;
  start)
    [ -n "$(guard_pids)" ] && exit 0
    rm -f "$PIDF"
    setsid sh "$0" run </dev/null >/dev/null 2>&1 &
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
  if [ "$KU" = 1 ] && { [ "$KD" = 1 ] || [ "$P" = 1 ]; }; then
    ( sleep "$REC_SEC"; act_rec ) &
    TP=$!
  elif [ "$P" = 1 ] && [ "$KU" = 0 ] && [ "$KD" = 0 ]; then
    ( sleep "$FORCE_SEC"; act_force ) &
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
