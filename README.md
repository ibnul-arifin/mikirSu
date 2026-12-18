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
Sebelum patch, mikirSU memeriksa: kernel GKI 5.10+, header image ANDROID! (bukan vendor_boot),
ukuran wajar, dan KMI cocok. Jika ada yang merah, patch diblokir.
- Sumber "Dari perangkat" (butuh root): partisi dicadangkan dulu ke Download, hasil patch divalidasi (header, ukuran, muat di partisi),
  di-flash, lalu dibaca balik dan dicocokkan SHA-256. Bila tidak cocok, cadangan otomatis dikembalikan.
- Sumber file: salinan asli disimpan ke Download (`mikirsu_original_*.img`) sebelum patch. Simpan baik-baik untuk jaga-jaga.
- Tombol "Pulihkan" mengembalikan cadangan terakhir dengan verifikasi.
- Belum dipatch: hanya menu Beranda dan Setelan yang tampil.

## mikirSU adalah manager sungguhan (identitas kernel sendiri)
mikirSU tidak menumpang KernelSU Manager resmi. Workflow `.github/workflows/build.yml` membangun
**modul kernel (kernelsu.ko) sendiri untuk tiap KMI**, dengan identitas mikirSU tertanam di dalamnya:

- `KSU_PACKAGE_NAME = id.mikirsu.manager`
- `KSU_EXPECTED_SIZE` / `KSU_EXPECTED_HASH` = ukuran dan SHA-256 sertifikat tanda tangan `app/keystore/mikirsu-release.jks`

Job `build-lkm` memanggil workflow resmi KernelSU (`tiann/KernelSU/.github/workflows/ddk-lkm.yml@v3.3.2`),
yang mengompilasi `kernelsu.ko` untuk 8 KMI memakai image kernel GKI yang sudah mereka siapkan. Hasilnya
diikutkan ke APK sebagai `lib<KMI>_kernelsu.so`. Saat patch, mikirSU memanggil `ksud boot-patch -m <modul-ini>`
alih-alih memakai modul bawaan ksud (yang hanya mengenali manager resmi).

Konsekuensinya:
- **APK ini wajib ditandatangani dengan `app/keystore/mikirsu-release.jks`.** Mengganti kunci tanpa membangun
  ulang modul kernel (dengan hash baru) membuat kernel tidak mengenali mikirSU lagi.
- Kernel hasil patch mikirSU **hanya** mengenali mikirSU, bukan KernelSU Manager resmi atau manager lain.
  Sebaliknya, image yang dipatch oleh manager lain tidak akan dikenali mikirSU.
- Setelah dipatch dan diflash, buka mikirSU: karena kernel mengenalinya sebagai manager, aplikasi langsung
  punya akses root (tidak perlu "memberi izin" ke diri sendiri). Tab Superuser dipakai untuk mengatur akses
  root aplikasi **lain**.
- Build jadi lebih lama (job `build-lkm` mengompilasi 8 modul kernel sebelum APK dibangun); wajar perlu
  belasan menit.
- Build-lkm memakai image container publik `ghcr.io/ylarod/ddk-min` milik komunitas KernelSU, bukan Anthropic
  atau mikirSU, jadi tunduk pada ketersediaan image tersebut.

Ganti kunci ini kapan pun kamu mau (lihat `app/keystore/README.md`), lalu update nilai
`KSU_EXPECTED_SIZE`/`KSU_EXPECTED_HASH` di `.github/workflows/build.yml` agar tetap sinkron.

## Penting: daemon ksud harus terpasang sebelum reboot pertama
Modul kernel (.ko) yang aktif di kernel space TIDAK CUKUP membuat mikirSU dikenali sebagai manager.
KernelSU juga butuh binary daemon di `/data/adb/ksud`, yang dipanggil KERNEL SENDIRI saat boot
(lewat shim kecil yang ikut disuntik ke ramdisk saat patch) untuk menentukan APK mana yang sah
jadi manager. Tanpa file ini, root tidak pernah aktif untuk siapa pun, walau patch-nya sendiri valid.

mikirSU sekarang mencoba memasang daemon ini otomatis (`ksud install`) tepat setelah patch berhasil,
selama masih ada akses root saat itu (mis. dari metode root lain yang masih aktif di HP sebelum
diganti). Ada juga tombol manual **"Pasang daemon ksud"** di panel Patch untuk dicoba ulang kapan saja.

**Kalau proses otomatis gagal karena belum ada akses root sama sekali**, jalankan manual lewat shell
root lain (ADB root, atau shell di custom recovery seperti OrangeFox) **sebelum reboot pertama**
memakai image hasil patch:
```
<path-ke-libksud.so-di-dalam-APK> install
```
Path persisnya ada di info aplikasi (`nativeLibraryDir`), biasanya sesuatu seperti
`/data/app/~~.../id.mikirsu.manager-.../lib/arm64/libksud.so`.

## Koreksi: pengenalan manager tidak butuh daemon
Setelah membaca lebih dalam kode kernel KernelSU (`throne_tracker.c`), ternyata pencarian dan
verifikasi APK manager (cocokkan nama paket + sertifikat) dipanggil LANGSUNG oleh modul kernel
saat modulnya di-init (`core/init.c` memanggil `track_throne()`), dan dipantau ulang otomatis
setiap `/data/system/packages.list` berubah (`pkg_observer.c`). Ini proses kernel murni, TIDAK
bergantung pada daemon `/data/adb/ksud`. Saran sebelumnya (memasang daemon sebelum reboot pertama)
ditarik sebagai syarat wajib; daemon itu tetap berguna, tapi untuk fitur modul sistem dan
perkakas tambahan, bukan untuk pengenalan manager dasar.

Beranda sekarang punya kartu diagnosis terpisah: mikirSU bertanya ke kernel "versi KSU berapa"
lewat `ksud debug version` TANPA syarat root (query ini murni baca, tidak butuh privilege), jadi
bisa memastikan modul kernel benar-benar aktif terlepas dari apakah mikirSU sudah dikenali sebagai
manager atau belum. Kalau kartu ini menunjukkan modul TIDAK aktif setelah reboot memakai hasil
patch baru, itu tanda modul gagal termuat di kernel (soal teknis kernel/KMI/relokasi), bukan soal
izin atau daemon.
