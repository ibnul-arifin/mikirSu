#!/system/bin/sh
# mikirSU pelindung bootloop (post-fs-data.d)
# Hitung boot yang belum selesai. Jika sudah >= batas, matikan semua modul.
D=/data/adb/mikirsu
CFG=$D/config
mkdir -p "$D"
ON=$(grep '^boot_guard=' "$CFG" 2>/dev/null | cut -d= -f2)
LIMIT=$(grep '^boot_limit=' "$CFG" 2>/dev/null | cut -d= -f2)
[ "$ON" = "0" ] && exit 0
[ -n "$LIMIT" ] || LIMIT=3
N=$(cat "$D/boot_count" 2>/dev/null)
[ -n "$N" ] || N=0
if [ "$N" -ge "$LIMIT" ]; then
  : > "$D/tripped_list"
  for m in /data/adb/modules/*/; do
    [ -f "${m}module.prop" ] || continue
    [ -f "${m}disable" ] && continue
    basename "$m" >> "$D/tripped_list"
    touch "${m}disable"
  done
  date +%s > "$D/tripped_at"
  echo 0 > "$D/boot_count"
else
  echo $((N+1)) > "$D/boot_count"
fi
exit 0
