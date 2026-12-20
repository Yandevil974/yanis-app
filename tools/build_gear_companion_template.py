#!/usr/bin/env python3
"""
Construit pendant le build CI (`apk.yml`) le modèle officiel `gear_companion_template.apk`
compilé avec Google Android SDK `aapt2` + `android.jar` :
  - AndroidManifest.xml binaire compilé par `aapt2` avec `android:hasCode="false"` (exactement
    comme `CompanionManifest.kt` de Tizen Archive : indique à Samsung Gear S Plugin qu'il s'agit
    d'un transporteur pur `assets/watcher.<tpk|wgt>` et non d'une app Android SAP Provider)
  - resources.arsc non compressé + icône PNG `res/drawable-nodpi-v4/ic_watch.png` (requis par One UI 6.1)
  - Aucun `classes.dex` (`hasCode="false"`)
Aucune clé privée n'est incluse dans ce modèle (il est non signé et re-signé sur le Z Fold 5 via AndroidKeyStore).
"""
import os
import struct
import subprocess
import sys
import tempfile
import zipfile
import zlib


def make_watch_icon_png(size: int = 96) -> bytes:
    """Génère une icône PNG RGBA 96x96 propre (anneau cyan/or YANIS sur fond sombre)."""
    rows = []
    cx = cy = (size - 1) / 2.0
    r_outer = size * 0.44
    r_ring = size * 0.36
    r_core = size * 0.16
    for y in range(size):
        row = bytearray([0])  # filtre PNG None
        for x in range(size):
            dx = x - cx
            dy = y - cy
            d = (dx * dx + dy * dy) ** 0.5
            if d > r_outer:
                row += bytes([0, 0, 0, 0])
            elif d > r_ring:
                row += bytes([245, 184, 65, 255])
            elif d < r_core:
                row += bytes([53, 214, 255, 255])
            else:
                row += bytes([12, 22, 38, 255])
        rows.append(bytes(row))

    raw = b"".join(rows)

    def chunk(tag: bytes, data: bytes) -> bytes:
        crc = zlib.crc32(tag + data) & 0xFFFFFFFF
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", crc)

    ihdr = struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0)
    idat = zlib.compress(raw, 9)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", idat) + chunk(b"IEND", b"")


MANIFEST_XML = """<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="com.yanis.arc.wcarrier.tpl000000"
    android:versionCode="1"
    android:versionName="YANIS_TPL_VER_NAME">

    <uses-sdk
        android:minSdkVersion="26"
        android:targetSdkVersion="34" />

    <uses-permission android:name="com.samsung.wmanager.APP" />

    <application
        android:hasCode="false"
        android:allowBackup="false"
        android:icon="@drawable/ic_watch"
        android:label="YANIS_TPL_APP_LABEL">
        <meta-data
            android:name="com.yanis.arc.TIZEN_PACKAGE_ID"
            android:value="YANIS_TPL_TIZEN_ID" />
        <meta-data
            android:name="com.yanis.arc.TIZEN_VERSION"
            android:value="YANIS_TPL_TIZEN_VER" />
        <meta-data
            android:name="com.yanis.arc.TIZEN_KIND"
            android:value="YANIS_TPL_EXT_KIND" />
        <activity
            android:name="com.yanis.arc.gear.CompanionMarker"
            android:exported="true">
            <intent-filter>
                <action android:name="com.yanis.arc.COMPANION" />
            </intent-filter>
        </activity>
    </application>
</manifest>
"""


def main() -> None:
    if len(sys.argv) != 2:
        print("Usage: build_gear_companion_template.py <sortie_template.apk>", file=sys.stderr)
        sys.exit(2)

    out_apk = os.path.abspath(sys.argv[1])
    android_home = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if not android_home or not os.path.isdir(android_home):
        raise RuntimeError("ANDROID_HOME introuvable.")

    build_tools_root = os.path.join(android_home, "build-tools")
    bt_versions = sorted(os.listdir(build_tools_root), reverse=True)
    if not bt_versions:
        raise RuntimeError("Aucun build-tools trouvé dans ANDROID_HOME.")
    bt_dir = os.path.join(build_tools_root, bt_versions[0])
    aapt2 = os.path.join(bt_dir, "aapt2")

    platforms_root = os.path.join(android_home, "platforms")
    plat_candidates = sorted(os.listdir(platforms_root), reverse=True)
    android_jar = None
    for p in plat_candidates:
        cand = os.path.join(platforms_root, p, "android.jar")
        if os.path.isfile(cand):
            android_jar = cand
            break
    if not android_jar:
        raise RuntimeError("android.jar introuvable dans ANDROID_HOME/platforms.")

    with tempfile.TemporaryDirectory() as td:
        manifest_path = os.path.join(td, "AndroidManifest.xml")
        with open(manifest_path, "w", encoding="utf-8") as f:
            f.write(MANIFEST_XML)

        res_dir = os.path.join(td, "res", "drawable-nodpi")
        os.makedirs(res_dir, exist_ok=True)
        icon_path = os.path.join(res_dir, "ic_watch.png")
        with open(icon_path, "wb") as f:
            f.write(make_watch_icon_png(96))

        flat_dir = os.path.join(td, "flat")
        os.makedirs(flat_dir, exist_ok=True)
        subprocess.run(
            [aapt2, "compile", icon_path, "-o", flat_dir],
            check=True,
        )
        flat_files = [
            os.path.join(flat_dir, fn) for fn in sorted(os.listdir(flat_dir)) if fn.endswith(".flat")
        ]
        if not flat_files:
            raise RuntimeError("Aucun fichier .flat produit par aapt2 compile.")

        linked_apk = os.path.join(td, "linked.apk")
        subprocess.run(
            [
                aapt2,
                "link",
                "-o",
                linked_apk,
                "-I",
                android_jar,
                "--manifest",
                manifest_path,
                *flat_files,
            ],
            check=True,
        )

        os.makedirs(os.path.dirname(out_apk), exist_ok=True)
        with zipfile.ZipFile(linked_apk, "r") as zin, zipfile.ZipFile(out_apk, "w") as zout:
            for info in zin.infolist():
                if info.is_dir() or info.filename.startswith("META-INF/"):
                    continue
                data = zin.read(info.filename)
                zi = zipfile.ZipInfo(info.filename, date_time=(2026, 1, 1, 0, 0, 0))
                zi.compress_type = zipfile.ZIP_STORED
                zout.writestr(zi, data)

        print(f"OK modèle compagnon sans code (hasCode=false) généré : {out_apk} ({os.path.getsize(out_apk)} octets)")


if __name__ == "__main__":
    main()
