# mikirSU

Root manager bergaya Material You (Kotlin + Jetpack Compose).

## Alur pemakaian
1. **Belum dipatch**: Beranda menampilkan **Tidak terpasang**. Ketuk kartu status, pilih Patch.
   Pilih boot.img / init_boot.img (dari firmware), pilih KMI (terdeteksi otomatis), hasil disimpan ke Download.
2. Flash hasilnya (fastboot / Odin / TWRP), reboot, buka mikirSU, beri izin root. Status jadi **Berfungsi**.
3. Setelah terpasang, kartu status yang sama dipakai untuk pindai ulang, patch ulang, dan pulihkan boot asli.

## Fitur
- Superuser: tanpa aplikasi sistem, filter All/ROOT/Kustom, Profil Aplikasi, Root Sementara (otomatis dicabut),
  **Kunci darurat** (ikon gembok: cabut semua izin sekaligus, bisa dipulihkan).
- Modul: aktif/nonaktif, copot, Aksi, WebUI, pasang zip, **banner selalu tampil bila modul punya**
  (`banner=` di module.prop, atau file banner.png/jpg/webp di folder modul), **profil modul** (simpan/terapkan set modul).
- **Pelindung bootloop**: boot gagal berulang (batas 2/3/5x) -> semua modul dimatikan otomatis; kartu pemulihan
  (pulihkan semua / separuh untuk mencari pelaku) muncul di Beranda.
- **Tombol darurat** (jalan di sisi sistem, tetap hidup saat UI hang):
  tahan Power N detik = reboot paksa; tahan Vol Atas + Vol Bawah atau Vol Atas + Power = reboot ke recovery.
- **Skor kesehatan** sistem di Beranda.
- Menu power: reboot, reboot cepat, **reboot paksa**, recovery, bootloader, download, EDL.

## Build
Push ke GitHub; workflow `.github/workflows/build.yml` mengambil `libksud.so` dari rilis KernelSU terbaru
(sudah membawa magiskboot dan modul kernel semua KMI) lalu membangun APK **rilis** (R8) dan mengunggahnya sebagai artifact.
Lokal: taruh `libksud.so` (arm64) di `app/src/main/jniLibs/arm64-v8a/`.

## Catatan jujur
- Izin root sungguhan per aplikasi diputuskan driver di kernel. Daftar izin disimpan di
  `/data/adb/mikirsu/allow.list`; sambungkan ke kernel di `Backend.syncAllow()` sesuai driver Anda.
- Opsi ksud (`boot-patch`, `feature set`, `boot-restore`) bisa berbeda antar versi; cek `ksud --help`.
- Pelindung bootloop memakai `post-fs-data.d` dan `service.d` (didukung KernelSU/Magisk). Urutan terhadap pemasangan modul
  bisa berbeda antar versi manajer.
- ksud berlisensi GPL-2.0; APK yang membawanya sebaiknya open source.
- Kode belum diuji di perangkat. Kirim log bila ada galat.

## Pembaruan: keselamatan patch (anti-brick)
Sebelum patch, mikirSU memeriksa: bootloader tidak terkunci, kernel GKI 5.10+, header image ANDROID! (bukan vendor_boot),
ukuran wajar, dan KMI cocok. Jika ada yang merah, patch diblokir.
- Sumber "Dari perangkat" (butuh root): partisi dicadangkan dulu ke Download, hasil patch divalidasi (header, ukuran, muat di partisi),
  di-flash, lalu dibaca balik dan dicocokkan SHA-256. Bila tidak cocok, cadangan otomatis dikembalikan.
- Sumber file: salinan asli disimpan ke Download (`mikirsu_original_*.img`) sebelum patch. Simpan baik-baik untuk jaga-jaga.
- Tombol "Pulihkan" mengembalikan cadangan terakhir dengan verifikasi.
- Belum dipatch: hanya menu Beranda dan Setelan yang tampil.
