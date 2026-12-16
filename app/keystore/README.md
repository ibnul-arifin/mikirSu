# Kunci tanda tangan mikirSU

`mikirsu-release.jks` adalah kunci yang mengikat identitas mikirSU ke modul kernel
yang dibangun khusus untuknya (lihat `.github/workflows/build.yml`, job `build-lkm`).
Sertifikatnya: ukuran 891 byte, SHA-256 `9cd9e560ee1ab4497c35dbd7147d5c222f6e92a1eeea7c9a15e332dc722b9469`.

**Jangan ganti kunci ini** kecuali kamu juga mengganti `expected_size` dan `expected_hash`
di workflow dan membangun ulang modul kernelnya; kalau tidak, kernel tidak akan mengenali
mikirSU sebagai manager lagi.

Kata sandi ada di `keystore.properties` di folder yang sama. Ini kunci milik pribadi,
bukan praktik terbaik untuk distribusi massal, tapi cukup untuk proyek pribadi.
Simpan baik-baik: APK yang di-build dengan kunci berbeda tidak bisa menimpa (update)
yang sudah terpasang tanpa uninstall dulu.
