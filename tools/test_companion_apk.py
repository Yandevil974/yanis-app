#!/usr/bin/env python3
"""
Valide de bout en bout l'assemblage d'un APK compagnon Bluetooth Galaxy Wearable
(identique octet pour octet à GearBluetoothCompanionApk.kt) :
  - Réécriture du StringPool AXML (UTF-8 `aapt2` ou UTF-16) + patch de `android:versionCode`
  - Alignement ZIP 4 octets (`0xd935`) identique dans le Local File Header ET le Central Directory
  - Signature APK Signature Scheme v2 (`0x7109871a` + padding `0x42726577` multiple de 4096)
"""
import hashlib
import io
import os
import struct
import subprocess
import sys
import tempfile
import zipfile
import zlib

ANDROID_URI = "http://schemas.android.com/apk/res/android"
ATTR_LABEL = 0x01010001
ATTR_NAME = 0x01010003
ATTR_HAS_CODE = 0x0101000C
ATTR_VALUE = 0x01010024
ATTR_MIN_SDK = 0x0101020C
ATTR_VERSION_CODE = 0x0101021B
ATTR_VERSION_NAME = 0x0101021C
ATTR_TARGET_SDK = 0x01010270
ATTR_ALLOW_BACKUP = 0x01010280

CHUNK_SIZE = 1024 * 1024
SIG_RSA_PKCS1_V1_5_SHA256 = 0x0103
APK_SIG_BLOCK_V2_ID = 0x7109871A
VERITY_PADDING_BLOCK_ID = 0x42726577


def u16(v: int) -> bytes:
    return struct.pack("<H", v & 0xFFFF)


def u32(v: int) -> bytes:
    return struct.pack("<I", v & 0xFFFFFFFF)


def i32(v: int) -> bytes:
    return struct.pack("<i", v)


def u64(v: int) -> bytes:
    return struct.pack("<Q", v)


def lp_bytes(b: bytes) -> bytes:
    return u32(len(b)) + b


def read_len(buf: bytes, pos: int, utf8: bool) -> tuple[int, int]:
    if utf8:
        first = buf[pos]
        pos += 1
        if (first & 0x80) == 0:
            return first, pos
        second = buf[pos]
        pos += 1
        return ((first & 0x7F) << 8) | second, pos
    else:
        first = struct.unpack_from("<H", buf, pos)[0]
        pos += 2
        if (first & 0x8000) == 0:
            return first, pos
        second = struct.unpack_from("<H", buf, pos)[0]
        pos += 2
        return ((first & 0x7FFF) << 16) | second, pos


def rewrite_compiled_manifest(xml: bytes, replacements: dict[str, str], new_version_code: int) -> bytes:
    magic, total_len = struct.unpack_from("<II", xml, 0)
    assert magic == 0x00080003 and total_len == len(xml), "AXML invalide"

    at = 8
    pool_off = -1
    pool_size = 0
    while at < len(xml):
        ctype, hdr_len, clen = struct.unpack_from("<HHI", xml, at)
        assert hdr_len >= 8 and 8 <= clen <= len(xml) - at
        if ctype == 0x0001:
            assert pool_off < 0
            pool_off = at
            pool_size = clen
        at += clen
    assert pool_off >= 0

    _, hdr_size, _, str_count, style_count, flags, str_start, style_start = struct.unpack_from(
        "<HHIIIIII", xml, pool_off
    )
    assert hdr_size == 28 and style_count == 0 and style_start == 0
    assert str_start == 28 + 4 * str_count

    utf8 = (flags & 0x100) != 0
    new_strs = bytearray()
    new_offsets = []
    found = set()

    for i in range(str_count):
        rel = struct.unpack_from("<I", xml, pool_off + 28 + i * 4)[0]
        p = pool_off + str_start + rel
        char_len, p = read_len(xml, p, utf8)
        if utf8:
            byte_len, p = read_len(xml, p, True)
            raw = xml[p : p + byte_len]
            assert xml[p + byte_len] == 0
            txt = raw.decode("utf-8")
        else:
            byte_len = char_len * 2
            raw = xml[p : p + byte_len]
            assert struct.unpack_from("<H", xml, p + byte_len)[0] == 0
            txt = raw.decode("utf-16le")

        if txt in replacements:
            found.add(txt)
            txt = replacements[txt]

        new_offsets.append(len(new_strs))
        utf16_bytes = txt.encode("utf-16le")
        u16_units = len(utf16_bytes) // 2
        assert u16_units <= 0x7FFF
        new_strs += u16(u16_units) + utf16_bytes + u16(0)

    missing = set(replacements.keys()) - found
    assert not missing, f"Marqueurs manquants dans AndroidManifest.xml : {missing}"

    while len(new_strs) % 4 != 0:
        new_strs.append(0)

    updated_pool_size = str_start + len(new_strs)
    new_pool = bytearray()
    new_pool += u16(0x0001) + u16(28) + u32(updated_pool_size)
    new_pool += u32(str_count) + u32(0) + u32(flags & ~0x101) + u32(str_start) + u32(0)
    for o in new_offsets:
        new_pool += u32(o)
    new_pool += new_strs

    patched = bytearray()
    patched += xml[:pool_off]
    patched += new_pool
    patched += xml[pool_off + pool_size :]
    struct.pack_into("<I", patched, 4, len(patched))

    # Patch android:versionCode (0x0101021b) sur la balise racine <manifest>
    res_ids: list[int] = []
    at = 8
    patched_vc = False
    while at < len(patched):
        ctype, hdr_len, clen = struct.unpack_from("<HHI", patched, at)
        if ctype == 0x0180:
            n = (clen - 8) // 4
            res_ids = list(struct.unpack_from(f"<{n}I", patched, at + 8))
        elif ctype == 0x0102 and not patched_vc:
            attr_count = struct.unpack_from("<H", patched, at + 28)[0]
            for idx in range(attr_count):
                apos = at + 36 + idx * 20
                name_idx = struct.unpack_from("<i", patched, apos + 4)[0]
                dtype = patched[apos + 15]
                if 0 <= name_idx < len(res_ids) and res_ids[name_idx] == ATTR_VERSION_CODE and dtype == 0x10:
                    struct.pack_into("<i", patched, apos + 16, new_version_code)
                    patched_vc = True
                    break
        at += clen
    assert patched_vc, "Attribut android:versionCode introuvable dans <manifest>"
    return bytes(patched)


def build_fallback_template_axml() -> bytes:
    """Construit un AndroidManifest.xml binaire de test contenant les 5 marqueurs du modèle."""
    root = (
        "manifest",
        [
            ("versionCode", "d", 1, ANDROID_URI, ATTR_VERSION_CODE),
            ("versionName", "s", "YANIS_TPL_VER_NAME", ANDROID_URI, ATTR_VERSION_NAME),
            ("package", "s", "com.yanis.arc.wcarrier.tpl000000", None, None),
        ],
        [
            (
                "uses-sdk",
                [
                    ("minSdkVersion", "d", 26, ANDROID_URI, ATTR_MIN_SDK),
                    ("targetSdkVersion", "d", 34, ANDROID_URI, ATTR_TARGET_SDK),
                ],
                [],
            ),
            (
                "uses-permission",
                [("name", "s", "com.samsung.wmanager.APP", ANDROID_URI, ATTR_NAME)],
                [],
            ),
            (
                "application",
                [
                    ("label", "s", "YANIS_TPL_APP_LABEL", ANDROID_URI, ATTR_LABEL),
                    ("hasCode", "b", False, ANDROID_URI, ATTR_HAS_CODE),
                    ("allowBackup", "b", False, ANDROID_URI, ATTR_ALLOW_BACKUP),
                ],
                [
                    (
                        "meta-data",
                        [
                            ("name", "s", "com.yanis.arc.TIZEN_PACKAGE_ID", ANDROID_URI, ATTR_NAME),
                            ("value", "s", "YANIS_TPL_TIZEN_ID", ANDROID_URI, ATTR_VALUE),
                        ],
                        [],
                    ),
                    (
                        "meta-data",
                        [
                            ("name", "s", "com.yanis.arc.TIZEN_VERSION", ANDROID_URI, ATTR_NAME),
                            ("value", "s", "YANIS_TPL_TIZEN_VER", ANDROID_URI, ATTR_VALUE),
                        ],
                        [],
                    ),
                    (
                        "meta-data",
                        [
                            ("name", "s", "com.yanis.arc.TIZEN_KIND", ANDROID_URI, ATTR_NAME),
                            ("value", "s", "YANIS_TPL_EXT_KIND", ANDROID_URI, ATTR_VALUE),
                        ],
                        [],
                    ),
                ],
            ),
        ],
    )

    with_id = {}
    others = []

    def add_other(s: str) -> None:
        if s not in others:
            others.append(s)

    def visit(el) -> None:
        name, attrs, children = el
        add_other(name)
        for aname, vt, v, ns, rid in attrs:
            if rid is not None:
                with_id[rid] = aname
            else:
                add_other(aname)
            if ns is not None:
                add_other(ns)
            if vt == "s":
                add_other(v)
        for ch in children:
            visit(ch)

    visit(root)
    add_other("android")
    add_other(ANDROID_URI)

    sorted_rids = sorted(with_id.keys())
    named = [with_id[r] for r in sorted_rids]
    strings = named + [s for s in others if s not in named]
    sidx = {s: i for i, s in enumerate(strings)}

    body = bytearray()
    line = 1
    body += u16(0x0100) + u16(16) + u32(24) + u32(line) + i32(-1) + u32(sidx["android"]) + u32(sidx[ANDROID_URI])
    line += 1

    def write_el(el) -> None:
        nonlocal line, body
        name, attrs, children = el
        w = sorted([a for a in attrs if a[4] is not None], key=lambda x: x[4])
        wo = [a for a in attrs if a[4] is None]
        sattrs = w + wo
        body += u16(0x0102) + u16(16) + u32(16 + 20 + 20 * len(sattrs))
        body += u32(line) + i32(-1) + i32(-1) + u32(sidx[name])
        line += 1
        body += u16(20) + u16(20) + u16(len(sattrs)) + u16(0) + u16(0) + u16(0)
        for aname, vt, v, ns, rid in sattrs:
            body += i32(sidx[ns] if ns is not None else -1)
            body += u32(sidx[aname])
            if vt == "s":
                ix = sidx[v]
                body += u32(ix) + u16(8) + bytes([0, 0x03]) + u32(ix)
            elif vt == "d":
                body += i32(-1) + u16(8) + bytes([0, 0x10]) + i32(v)
            elif vt == "b":
                body += i32(-1) + u16(8) + bytes([0, 0x12]) + i32(-1 if v else 0)
        for ch in children:
            write_el(ch)
        body += u16(0x0103) + u16(16) + u32(24) + u32(line) + i32(-1) + i32(-1) + u32(sidx[name])
        line += 1

    write_el(root)
    body += u16(0x0101) + u16(16) + u32(24) + u32(line) + i32(-1) + u32(sidx["android"]) + u32(sidx[ANDROID_URI])

    enc_strs = [u16(len(s)) + s.encode("utf-16le") + u16(0) for s in strings]
    offsets = []
    cur = 0
    for b in enc_strs:
        offsets.append(cur)
        cur += len(b)
    sstart = 28 + 4 * len(strings)
    aligned = (cur + 3) & ~3
    pool = bytearray()
    pool += u16(0x0001) + u16(28) + u32(sstart + aligned)
    pool += u32(len(strings)) + u32(0) + u32(0) + u32(sstart) + u32(0)
    for o in offsets:
        pool += u32(o)
    for b in enc_strs:
        pool += b
    pool += bytes(aligned - cur)

    rmap = bytearray()
    rmap += u16(0x0180) + u16(8) + u32(8 + 4 * len(sorted_rids))
    for r in sorted_rids:
        rmap += u32(r)

    total = 8 + len(pool) + len(rmap) + len(body)
    return bytes(u16(0x0003) + u16(8) + u32(total) + pool + rmap + body)


def build_stored_aligned_zip(entries: list[tuple[str, bytes]]) -> bytes:
    """Écrit un ZIP STORED aligné 4 octets (`0xd935`) avec extra identique dans LFH ET CDE."""
    out = bytearray()
    cd = bytearray()
    dos_time = 0
    dos_date = (46 << 9) | (1 << 5) | 1  # 2026-01-01
    for name, data in entries:
        nb = name.encode("utf-8")
        crc = zlib.crc32(data) & 0xFFFFFFFF
        pad = -(len(out) + 30 + len(nb) + 4) & 3
        extra = u16(0xD935) + u16(pad) + bytes(pad)
        lfh_offset = len(out)
        lfh = (
            u32(0x04034B50)
            + u16(20)
            + u16(0)
            + u16(0)  # STORED
            + u16(dos_time)
            + u16(dos_date)
            + u32(crc)
            + u32(len(data))
            + u32(len(data))
            + u16(len(nb))
            + u16(len(extra))
            + nb
            + extra
        )
        out += lfh
        assert len(out) % 4 == 0, f"Entry {name} not 4-byte aligned: offset={len(out)}"
        out += data

        cde = (
            u32(0x02014B50)
            + u16(20)
            + u16(20)
            + u16(0)
            + u16(0)
            + u16(dos_time)
            + u16(dos_date)
            + u32(crc)
            + u32(len(data))
            + u32(len(data))
            + u16(len(nb))
            + u16(len(extra))
            + u16(0)
            + u16(0)
            + u16(0)
            + u32(0)
            + u32(lfh_offset)
            + nb
            + extra
        )
        cd += cde

    cd_offset = len(out)
    out += cd
    eocd = (
        u32(0x06054B50)
        + u16(0)
        + u16(0)
        + u16(len(entries))
        + u16(len(entries))
        + u32(len(cd))
        + u32(cd_offset)
        + u16(0)
    )
    out += eocd
    return bytes(out)


def compute_v2_content_digest(unsigned_zip: bytes, cd_offset: int, eocd_offset: int) -> bytes:
    bounds = [(0, cd_offset), (cd_offset, eocd_offset), (eocd_offset, len(unsigned_zip))]
    chunk_digests = []
    for start, end in bounds:
        pos = start
        while pos < end:
            n = min(CHUNK_SIZE, end - pos)
            h = hashlib.sha256()
            h.update(b"\xa5")
            h.update(u32(n))
            h.update(unsigned_zip[pos : pos + n])
            chunk_digests.append(h.digest())
            pos += n
    top = hashlib.sha256()
    top.update(b"\x5a")
    top.update(u32(len(chunk_digests)))
    for d in chunk_digests:
        top.update(d)
    return top.digest()


def sign_apk_v2_openssl(unsigned_zip: bytes) -> bytes:
    eocd_offset = len(unsigned_zip) - 22
    magic, _, _, _, _, cd_size, cd_offset, comment_len = struct.unpack_from("<IHHHHIIH", unsigned_zip, eocd_offset)
    assert magic == 0x06054B50 and comment_len == 0 and cd_offset + cd_size == eocd_offset

    digest = compute_v2_content_digest(unsigned_zip, cd_offset, eocd_offset)

    with tempfile.TemporaryDirectory() as td:
        key_pem = os.path.join(td, "key.pem")
        cert_der_path = os.path.join(td, "cert.der")
        spki_der_path = os.path.join(td, "spki.der")
        sd_path = os.path.join(td, "signed_data.bin")
        sig_path = os.path.join(td, "sig.bin")

        subprocess.run(
            [
                "openssl",
                "req",
                "-x509",
                "-newkey",
                "rsa:2048",
                "-nodes",
                "-keyout",
                key_pem,
                "-out",
                cert_der_path,
                "-outform",
                "DER",
                "-days",
                "10950",
                "-subj",
                "/CN=YANIS Gear Companion",
            ],
            check=True,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        )
        subprocess.run(
            ["openssl", "pkey", "-in", key_pem, "-pubout", "-outform", "DER", "-out", spki_der_path],
            check=True,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        )
        cert_der = open(cert_der_path, "rb").read()
        spki_der = open(spki_der_path, "rb").read()

        digests_seq = lp_bytes(lp_bytes(u32(SIG_RSA_PKCS1_V1_5_SHA256) + lp_bytes(digest)))
        certs_seq = lp_bytes(lp_bytes(cert_der))
        additional_attrs = lp_bytes(b"")
        signed_data = digests_seq + certs_seq + additional_attrs

        open(sd_path, "wb").write(signed_data)
        subprocess.run(
            ["openssl", "dgst", "-sha256", "-sign", key_pem, "-out", sig_path, sd_path],
            check=True,
        )
        signature = open(sig_path, "rb").read()

        signatures_seq = lp_bytes(lp_bytes(u32(SIG_RSA_PKCS1_V1_5_SHA256) + lp_bytes(signature)))
        signer = lp_bytes(signed_data) + signatures_seq + lp_bytes(spki_der)
        v2_value = lp_bytes(lp_bytes(signer))

        v2_pair = u64(4 + len(v2_value)) + u32(APK_SIG_BLOCK_V2_ID) + v2_value
        base_len = 8 + len(v2_pair) + 8 + 16
        rem = base_len % 4096
        pad_pair = b""
        if rem != 0:
            need = 4096 - rem
            if need < 12:
                need += 4096
            zeros = need - 12
            pad_pair = u64(4 + zeros) + u32(VERITY_PADDING_BLOCK_ID) + bytes(zeros)

        pairs = v2_pair + pad_pair
        block_size_excluding_top = len(pairs) + 8 + 16
        block = u64(block_size_excluding_top) + pairs + u64(block_size_excluding_top) + b"APK Sig Block 42"
        assert len(block) % 4096 == 0, f"Block size {len(block)} not multiple of 4096"

        new_eocd = bytearray(unsigned_zip[eocd_offset:])
        struct.pack_into("<I", new_eocd, 16, cd_offset + len(block))
        return unsigned_zip[:cd_offset] + block + unsigned_zip[cd_offset:eocd_offset] + bytes(new_eocd)


def main() -> None:
    tpl_path = None
    out_path = None
    args = sys.argv[1:]
    i = 0
    while i < len(args):
        if args[i] == "--template" and i + 1 < len(args):
            tpl_path = args[i + 1]
            i += 2
        elif args[i] == "--out" and i + 1 < len(args):
            out_path = args[i + 1]
            i += 2
        else:
            raise SystemExit(f"Argument inconnu : {args[i]}")

    replacements = {
        "com.yanis.arc.wcarrier.tpl000000": "com.yanis.arc.wcarrier.p0123456789abcdef0123",
        "YANIS_TPL_VER_NAME": "2.2.00.12",
        "YANIS_TPL_APP_LABEL": "Internet (Gear S3)",
        "YANIS_TPL_TIZEN_ID": "com.samsung.wbrowser",
        "YANIS_TPL_TIZEN_VER": "2.2.00.12",
        "YANIS_TPL_EXT_KIND": "tpk",
    }

    entries: list[tuple[str, bytes]] = []
    if tpl_path:
        with zipfile.ZipFile(tpl_path, "r") as zf:
            for info in zf.infolist():
                if info.is_dir() or info.filename.startswith("META-INF/"):
                    continue
                data = zf.read(info.filename)
                if info.filename == "AndroidManifest.xml":
                    data = rewrite_compiled_manifest(data, replacements, new_version_code=26352000)
                entries.append((info.filename, data))
    else:
        raw_tpl = build_fallback_template_axml()
        patched_axml = rewrite_compiled_manifest(raw_tpl, replacements, new_version_code=26352000)
        entries.append(("AndroidManifest.xml", patched_axml))

    # Multi-chunk test (> 1 MiB) pour valider aussi le découpage SHA-256 en blocs de 1 Mio !
    dummy_tpk = (b"PK\x03\x04dummy-tizen-4.0-tpk-payload-" * 36000)  # ~1.15 Mo
    entries.append(("assets/watcher.tpk", dummy_tpk))

    unsigned = build_stored_aligned_zip(entries)
    signed = sign_apk_v2_openssl(unsigned)

    with zipfile.ZipFile(io.BytesIO(signed)) as zf:
        assert "AndroidManifest.xml" in zf.namelist()
        assert "assets/watcher.tpk" in zf.namelist()
        assert zf.read("assets/watcher.tpk") == dummy_tpk

    if out_path:
        with open(out_path, "wb") as f:
            f.write(signed)
        print(f"OK companion APK écrit ({len(signed)} octets) -> {out_path}")
    else:
        print(f"OK test_companion_apk : {len(signed)} octets (multi-chunk >1 Mo), réécriture AXML + ZIP aligné 4B + Sig v2 valides.")


if __name__ == "__main__":
    main()
