#!/system/bin/sh
# mikirSU pelindung bootloop bawaan (post-fs-data.d) — selalu aktif, batas tetap 3x.
# Hitung boot yang belum selesai. Jika sudah 3x gagal berturut-turut, matikan semua modul.
D=/data/adb/mikirsu
LIMIT=3
mkdir -p "$D"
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
