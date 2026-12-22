# mikirSU

Root manager bergaya Material You (Kotlin + Jetpack Compose).

## Alur pemakaian
1. **Belum dipatch**: Beranda menampilkan **Tidak terpasang**. Ketuk kartu status, pilih Patch.
   Pilih boot.img / init_boot.img (dari firmware), pilih KMI (terdeteksi otomatis), hasil disimpan ke Download.
2. Flash hasilnya (fastboot / Odin / TWRP), reboot, buka mikirSU. Karena paket + tanda tangan APK cocok
   dengan yang tertanam di modul kernel, kernel mengenalinya sebagai manager; aplikasi langsung mendapat
   root lewat `libksud.so debug su` (tidak perlu `su` atau `/data/adb/ksud` lebih dulu). Status jadi **Berfungsi**.
   Setelah root aktif, aplikasi otomatis memasang daemon `/data/adb/ksud` dari `libksud.so` bawaan APK dan
   memeriksa hash-nya (daemon sisa manager lain, mis. KernelSU Next, diganti; UAPI-nya berbeda).
3. Setelah terpasang, kartu status yang sama dipakai untuk pindai ulang, patch ulang, dan pulihkan boot asli.

## Catatan build
- KernelSU v3.3.2 hanya menerima APK Signing Block v2 (`0x7109871a`) dan verity padding (`0x42726577`).
  Blok SDKP (`0x504b4453`) yang ditambahkan AGP membuat `is_manager: 0` walau sertifikat cocok, jadi
  workflow membuangnya dengan `scripts/strip_unsupported_apk_blocks.py` lalu memverifikasi ulang APK.
- KMI dideteksi dari `androidNN` di versi kernel; bila kernel kustom menghapus penanda itu, dipetakan
  dari versi kernel GKI (5.10 → `android12-5.10`, 5.15 → `android13-5.15`, dst.).

## Fitur
- Superuser: tanpa aplikasi sistem, filter All/ROOT/Kustom, Profil Aplikasi, Root Sementara (otomatis dicabut),
  **Kunci darurat** (ikon gembok: cabut semua izin sekaligus, bisa dipulihkan).
- Modul: aktif/nonaktif, copot, Aksi, WebUI, pasang zip, **banner selalu tampil bila modul punya**
  (`banner=` di module.prop, atau file banner.png/jpg/webp di folder modul), **profil modul** (simpan/terapkan set modul).
- **Pelindung bootloop** (selalu aktif, tanpa opsi): boot gagal 3x berturut-turut -> semua modul
  dimatikan otomatis; kartu pemulihan (pulihkan semua / separuh untuk mencari pelaku) muncul di Beranda.
- **Tombol darurat** (selalu aktif, jalan di sisi sistem, tetap hidup saat UI hang):
  tahan Power 8 detik = reboot paksa; tahan Vol Atas + Vol Bawah atau Vol Atas + Power 5 detik = reboot ke recovery.
- **Setelan KernelSU**: `su_compat`, `kernel_umount`, `selinux_hide` (default aktif), `sulog`, `adb_root`,
  `shell_su_adb_only` (hanya ditampilkan bila kernel yang berjalan benar-benar mendukungnya). Semua pilihan
  diterapkan ke kernel lalu disimpan ke `/data/adb/ksu/.feature_config` (`ksud feature save`) agar otomatis
  dimuat lagi saat boot.
- **SusFS**: guard LKM SusFS v2.3.0 (dari rilis KernelSU Next v3.4.2, per KMI) dimuat lewat `ksud insmod`
  agar jejak root, mount, dan simbol kernel disembunyikan. Bisa dinyalakan/dimatikan di Setelan dan
  otomatis dimuat ulang saat boot lewat `service.d`.
- Menu power: reboot, reboot cepat, **reboot paksa**, recovery, bootloader, download, EDL.

## Build
Push ke GitHub; workflow `.github/workflows/build.yml` mengambil `libksud.so` dari rilis KernelSU v3.3.2
(sama dengan versi source kernel), mengunduh `susfs_guard_lkm.ko` per KMI dari rilis KernelSU Next v3.4.2
(dengan verifikasi SHA-256), lalu mengompilasi `kernelsu.ko` untuk 8 KMI (memakai Docker `ghcr.io/ylarod/ddk-min`) dengan identitas
manager mikirSU tertanam di modul, kemudian membangun APK **rilis** (R8) dan mengunggahnya sebagai artifact.
Lokal: taruh `libksud.so` (arm64) di `app/src/main/jniLibs/arm64-v8a/`.

## Catatan jujur
- Tab Superuser untuk aplikasi lain masih menyimpan daftar izin di `/data/adb/mikirsu/allow.list`;
  daftar itu **belum tersambung ke allowlist kernel KernelSU**, jadi pembatasan root aplikasi lain
  lewat UI belum ditegakkan kernel. Yang sudah bekerja: mikirSU dikenali kernel sebagai manager dan
  mendapat root untuk dirinya sendiri (plus fitur modul/ksud).
- Opsi ksud (`boot-patch`, `feature set`, `boot-restore`) bisa berbeda antar versi; cek `ksud --help`.
- Pelindung bootloop memakai `post-fs-data.d` dan `service.d` (skrip dijalankan oleh daemon ksud).
  Urutan terhadap pemasangan modul bisa berbeda antar versi manajer.
- ksud berlisensi GPL-2.0; APK yang membawanya sebaiknya open source.
- Kirim log bila ada galat.

## Pembaruan: keselamatan patch (anti-brick)
Sebelum patch, mikirSU memeriksa: kernel GKI 5.10+, header image ANDROID! (bukan vendor_boot),
ukuran wajar, dan KMI cocok. Jika ada yang merah, patch diblokir.
- Sumber "Dari perangkat" (butuh root): partisi dicadangkan dulu ke Download, hasil patch divalidasi (header, ukuran, muat di partisi),
  di-flash, lalu dibaca balik dan dicocokkan SHA-256. Bila tidak cocok, cadangan otomatis dikembalikan.
- Sumber file: salinan asli disimpan ke Download (`mikirsu_original_*.img`) sebelum patch. Simpan baik-baik untuk jaga-jaga.
- Tombol "Pulihkan" mengembalikan cadangan terakhir dengan verifikasi.
- Belum dipatch: hanya menu Beranda dan Setelan yang tampil.

## mikirSU adalah manager sungguhan (identitas kernel sendiri)
mikirSU tidak menumpang KernelSU Manager resmi. Workflow `.github/workflows/build.yml` membangun
**modul kernel (kernelsu.ko) sendiri untuk tiap KMI** dari source KernelSU v3.3.2, dengan identitas
mikirSU tertanam di dalamnya:

- `KSU_PACKAGE_NAME = id.mikirsu.manager`
- `KSU_EXPECTED_SIZE` / `KSU_EXPECTED_HASH` = ukuran dan SHA-256 sertifikat tanda tangan `app/keystore/mikirsu-release.jks`
  (891 byte, `9cd9e560...b9469`)

Modul dibangun langsung di job `build` (Docker `ddk-min`) lalu diikutkan ke APK sebagai
`lib<KMI>_kernelsu.so`. Saat patch, mikirSU memanggil `ksud boot-patch -m <modul-ini>` alih-alih
memakai modul bawaan ksud (yang hanya mengenali manager resmi).

Konsekuensinya:
- **APK ini wajib ditandatangani dengan `app/keystore/mikirsu-release.jks`.** Mengganti kunci tanpa membangun
  ulang modul kernel (dengan hash baru) membuat kernel tidak mengenali mikirSU lagi.
- Kernel hasil patch mikirSU **hanya** mengenali mikirSU, bukan KernelSU Manager resmi atau manager lain.
  Sebaliknya, image yang dipatch oleh manager lain tidak akan dikenali mikirSU.
- Setelah dipatch dan diflash, buka mikirSU: karena kernel mengenalinya sebagai manager, aplikasi langsung
  punya akses root (tidak perlu "memberi izin" ke diri sendiri). Tab Superuser dipakai untuk mengatur akses
  root aplikasi **lain** (lihat catatan jujur di atas soal status integrasinya).
- Build jadi lebih lama (8 modul kernel dikompilasi sebelum APK dibangun); wajar perlu belasan menit.
- Build memakai image container publik `ghcr.io/ylarod/ddk-min` milik komunitas KernelSU, bukan Anthropic
  atau mikirSU, jadi tunduk pada ketersediaan image tersebut.

Ganti kunci ini kapan pun kamu mau (lihat `app/keystore/README.md`), lalu update nilai
`EXPECTED_SIZE`/`EXPECTED_HASH` di `.github/workflows/build.yml` dan `Backend.EXPECTED_CERT_*` di `Core.kt`
agar tetap sinkron.

## Root manager, `su`, dan daemon ksud
Ada tiga hal berbeda yang sering tertukar:

1. **Pengenalan manager oleh kernel.** Modul kernel mencari APK dengan paket `id.mikirsu.manager` di
   `/data/app`, lalu mencocokkan ukuran + SHA-256 sertifikat APK dengan yang tertanam di modul.
   Ini murni kerja kernel (pada mode LKM boot, dipicu saat `packages.list` diperbarui setelah zygote
   start), **tidak butuh daemon `/data/adb/ksud`**.
2. **Akses root untuk mikirSU sendiri.** Dulu `Sh` memanggil `su`. Padahal `sucompat` KernelSU
   mengalihkan `/system/bin/su` ke `/data/adb/ksud`; di instalasi baru file itu belum ada (dan memasangnya
   butuh root) sehingga `su` gagal terus-menerus. Sekarang `Sh` memanggil `libksud.so` milik APK langsung
   dengan argumen `debug su`: `ksud` meminta root ke kernel lewat ioctl `KSU_IOCTL_GRANT_ROOT`, yang
   diizinkan untuk manager, lalu mengganti proses dengan `sh` sebagai root. Fallback `su` tetap ada
   untuk kondisi daemon sudah terpasang.
3. **Daemon `/data/adb/ksud`.** Dipakai kernel saat boot (rc hook `post-fs-data`, `services`,
   `boot-completed`) untuk menjalankan skrip modul dan perkakas tambahan. Setelah root pertama aktif,
   `VM.refresh` menjalankan `ksud install` sekali secara otomatis; tombol **Pasang daemon ksud** tetap
   tersedia untuk manual. Tanpa daemon, root manager dan `debug su` tetap jalan, tetapi skrip modul
   belum dijalankan saat boot.

Beranda punya kartu diagnosis modul kernel: mikirSU menjalankan `ksud debug version` tanpa root
(ioctl `GET_INFO` diizinkan untuk semua) dan menganggap modul aktif hanya bila versi kernel > 0.
Kalau kartu menunjukkan modul aktif tetapi status masih "Tidak terpasang", cek apakah APK yang
terpasang benar-benar build dari kunci yang sama (aplikasi menampilkan peringatan ketidakcocokan
sertifikat sebelum patch), lalu pindai ulang.
