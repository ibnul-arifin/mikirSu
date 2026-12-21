#!/usr/bin/env python3
"""Buang blok APK Signing Block yang ditolak KernelSU v3.3.2.

kernel/manager/apk_sign.c di KernelSU v3.3.2 hanya menerima dua ID blok:
  0x7109871a  APK Signature Scheme v2
  0x42726577  APK verity padding
Blok lain (mis. 0x504b4453 "SDKP" / SDK dependency metadata yang ditambahkan
AGP) membuat check_v2_signature() langsung goto invalid, sehingga kernel
menganggap APK manager palsu (is_manager: 0) meskipun sertifikatnya cocok.

Menghapus blok tak terpakai tidak merusak tanda tangan v2: blok signing tidak
ikut di-hash, dan offset central directory di EOCD dipatch. Setelahnya tetap
wajib diverifikasi dengan apksigner.
"""

import os
import struct
import sys
import tempfile

EOCD_MAGIC = b"PK\x05\x06"
SIG_BLOCK_MAGIC = b"APK Sig Block 42"
ALLOWED_IDS = {0x7109871A, 0x42726577}


def strip(path: str) -> None:
    data = open(path, "rb").read()
    eocd = data.rfind(EOCD_MAGIC, max(0, len(data) - 65557))
    if eocd < 0:
        raise SystemExit("EOCD tidak ditemukan")
    (cd_size, cd_offset) = struct.unpack_from("<II", data, eocd + 12)
    if data[cd_offset - 16:cd_offset] != SIG_BLOCK_MAGIC:
        raise SystemExit("APK Signing Block tidak ditemukan (APK belum ditandatangani v2?)")
    (block_size,) = struct.unpack_from("<Q", data, cd_offset - 24)
    start = cd_offset - block_size - 8
    if start < 0 or struct.unpack_from("<Q", data, start)[0] != block_size:
        raise SystemExit("Header APK Signing Block tidak konsisten")

    pos, end = start + 8, cd_offset - 24
    kept, removed, v2_count = [], [], 0
    while pos < end:
        (pair_len,) = struct.unpack_from("<Q", data, pos)
        pair_start = pos
        pair_end = pos + 8 + pair_len
        if pair_len < 4 or pair_end > end:
            raise SystemExit("Pair signing block rusak")
        (block_id,) = struct.unpack_from("<I", data, pos + 8)
        pair = data[pair_start:pair_end]
        if block_id in ALLOWED_IDS:
            kept.append(pair)
            if block_id == 0x7109871A:
                v2_count += 1
        else:
            removed.append(block_id)
        pos = pair_end
    if pos != end:
        raise SystemExit("Panjang signing block tidak pas")
    if v2_count != 1:
        raise SystemExit(f"Jumlah blok signature v2 harus 1, ditemukan {v2_count}")

    if not removed:
        print("Tidak ada blok tak didukung; APK dibiarkan apa adanya")
        return

    pairs = b"".join(kept)
    new_size = len(pairs) + 24
    new_block = (
        struct.pack("<Q", new_size) + pairs +
        struct.pack("<Q", new_size) + SIG_BLOCK_MAGIC
    )
    new_cd_offset = start + len(new_block)
    new_eocd = eocd - (cd_offset - new_cd_offset)

    out = bytearray(data[:start] + new_block + data[cd_offset:])
    if out[new_eocd:new_eocd + 4] != EOCD_MAGIC:
        raise SystemExit("Offset EOCD hasil patch salah")
    # cd_size tetap; hanya offset central directory yang bergeser.
    struct.pack_into("<I", out, new_eocd + 12, cd_size)
    struct.pack_into("<I", out, new_eocd + 16, new_cd_offset)

    mode = os.stat(path).st_mode & 0o7777
    fd, tmp = tempfile.mkstemp(prefix=".apk-strip-", dir=os.path.dirname(os.path.abspath(path)))
    try:
        with os.fdopen(fd, "wb") as f:
            f.write(out)
        os.chmod(tmp, mode)
        os.replace(tmp, path)
    finally:
        if os.path.exists(tmp):
            os.unlink(tmp)
    print("Dibuang: " + ", ".join(f"0x{b:08x}" for b in removed) + f"; ukuran {len(data)} -> {len(out)} byte")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(f"Pemakaian: {sys.argv[0]} <apk>")
    strip(sys.argv[1])
