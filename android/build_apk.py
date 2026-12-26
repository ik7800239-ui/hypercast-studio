#!/usr/bin/env python3
"""Build & Sign HyperCast Studio APK cleanly (WebRTC 1.3.10 + LevelPlay + Native JNI)."""
import math
import pathlib
import shutil
import struct
import subprocess
import zipfile
import zlib

ROOT = pathlib.Path(__file__).resolve().parent
TOOLCHAIN = pathlib.Path("/home/israil/.gemini/antigravity-ide/brain/050fee38-3351-4744-ac73-eaa896854b6c/scratch/toolchain")
ANDROID_JAR = TOOLCHAIN / "android-25.jar"
R8_JAR = TOOLCHAIN / "r8.jar"
ECJ_CP = "/usr/share/java/eclipse-jdt-core-compiler-batch.jar:/usr/share/java/eclipse-jdt-core.jar"

DEPS_DIR = ROOT / "deps"
LIBS_DIR = ROOT / "libs"
BUILD = ROOT / "build"
OUT_DIR = ROOT / "out"
WEB_DL_DIR = ROOT.parent / "web" / "downloads"
APK_NAME = "HyperCast-Studio-v1.0.0.apk"
KEYSTORE = ROOT / "hypercast-release.jks"


def write_png_rgba(path: pathlib.Path, w: int, h: int, px_fn) -> None:
    raw = bytearray()
    for y in range(h):
        raw.append(0)
        for x in range(w):
            r, g, b, a = px_fn(x, y, w, h)
            raw.extend((r, g, b, a))

    def chunk(tag: bytes, data: bytes) -> bytes:
        crc = zlib.crc32(tag + data) & 0xFFFFFFFF
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", crc)

    ihdr = struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)
    idat = zlib.compress(bytes(raw), 9)
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", idat) + chunk(b"IEND", b"")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(png)


def hypercast_icon_px(x: int, y: int, w: int, h: int):
    nx = (x - w / 2.0) / (w / 2.0)
    ny = (y - h / 2.0) / (h / 2.0)
    ax, ay = abs(nx), abs(ny)
    corner = max(ax - 0.56, 0.0) ** 2 + max(ay - 0.56, 0.0) ** 2
    if ax > 0.92 or ay > 0.92 or corner > 0.36 ** 2:
        return (0, 0, 0, 0)
    dist = math.hypot(nx, ny)
    if 0.58 <= dist <= 0.70:
        return (34, 211, 238, 255)  # Cyan reactor ring
    if 0.36 <= dist <= 0.44:
        return (236, 72, 153, 255)  # Magenta inner arc
    if dist < 0.22 and abs(nx * 0.8 + ny * 0.3) < 0.24:
        return (248, 250, 252, 255)  # White core
    return (10, 15, 28, 255)


def run(cmd):
    print("+", " ".join(str(c) for c in cmd[:12]), ("..." if len(cmd) > 12 else ""), flush=True)
    r = subprocess.run([str(c) for c in cmd], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    if r.stdout:
        print(r.stdout.strip(), flush=True)
    if r.returncode != 0:
        raise RuntimeError(f"Command failed ({r.returncode})")


def main() -> int:
    if BUILD.exists():
        shutil.rmtree(BUILD)
    for sub in ("gen", "obj", "dex"):
        (BUILD / sub).mkdir(parents=True, exist_ok=True)
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    WEB_DL_DIR.mkdir(parents=True, exist_ok=True)

    for dens, sz in (("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144)):
        write_png_rgba(ROOT / "res" / f"mipmap-{dens}" / "ic_launcher.png", sz, sz, hypercast_icon_px)

    if not KEYSTORE.is_file():
        run([
            "keytool", "-genkeypair", "-v",
            "-keystore", KEYSTORE,
            "-alias", "hypercast",
            "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000",
            "-storepass", "hypercast2026", "-keypass", "hypercast2026",
            "-dname", "CN=HyperCast, OU=Israil, O=HyperCastStudio, L=IN, C=IN",
        ])

    # Extract WebRTC classes.jar and native .so libs from AAR
    aar = DEPS_DIR / "stream-webrtc-android-1.3.10.aar"
    webrtc_jar = DEPS_DIR / "webrtc-classes.jar"
    jni_stage = BUILD / "jni_stage"
    with zipfile.ZipFile(aar, "r") as zf:
        if not webrtc_jar.is_file():
            webrtc_jar.write_bytes(zf.read("classes.jar"))
        for member in zf.namelist():
            if member.startswith("jni/") and member.endswith(".so"):
                rel_lib = "lib/" + member[len("jni/"):]
                dst = jni_stage / rel_lib
                dst.parent.mkdir(parents=True, exist_ok=True)
                dst.write_bytes(zf.read(member))

    run([
        "aapt", "package", "-f", "-m",
        "-J", BUILD / "gen",
        "-M", ROOT / "AndroidManifest.xml",
        "-S", ROOT / "res",
        "-I", ANDROID_JAR,
        "--extra-packages", "com.ironsource.sdk.mediation",
    ])

    java_files = []
    for base in (ROOT / "src", BUILD / "gen"):
        java_files.extend(sorted(str(p) for p in base.rglob("*.java")))

    cp_jars = [
        str(ANDROID_JAR),
        str(webrtc_jar),
        *[str(p) for p in sorted(LIBS_DIR.rglob("*.jar"))],
    ]
    run([
        "java", "-cp", ECJ_CP,
        "org.eclipse.jdt.internal.compiler.batch.Main",
        "-1.8", "-nowarn", "-cp", ":".join(cp_jars), "-d", BUILD / "obj", *java_files,
    ])

    class_files = sorted(str(p) for p in (BUILD / "obj").rglob("*.class"))
    dex_jars = [
        str(webrtc_jar),
        str(LIBS_DIR / "androidx-annotation-1.3.0.jar"),
        str(LIBS_DIR / "levelplay" / "mediation-sdk-9.8.0.jar"),
        str(LIBS_DIR / "levelplay" / "omsdk-android-1.5.7.jar"),
        str(LIBS_DIR / "levelplay" / "kotlin-stdlib-2.1.21.jar"),
    ]
    run([
        "java", "-Xmx1536m", "-cp", R8_JAR, "com.android.tools.r8.D8",
        "--min-api", "24", "--lib", ANDROID_JAR,
        "--output", BUILD / "dex",
        *class_files, *dex_jars,
    ])

    unsigned_apk = BUILD / "unsigned.apk"
    aligned_apk = BUILD / "aligned.apk"
    out_apk = OUT_DIR / APK_NAME

    run([
        "aapt", "package", "-f",
        "-M", ROOT / "AndroidManifest.xml",
        "-S", ROOT / "res",
        "-I", ANDROID_JAR,
        "-F", unsigned_apk,
    ])

    # Add all classes*.dex + native lib/<abi>/*.so cleanly into APK
    dex_files = sorted(p.name for p in (BUILD / "dex").glob("classes*.dex"))
    with zipfile.ZipFile(unsigned_apk, "a") as zf:
        for df in dex_files:
            zf.write(BUILD / "dex" / df, arcname=df, compress_type=zipfile.ZIP_DEFLATED)
        for so in sorted(jni_stage.rglob("*.so")):
            rel = so.relative_to(jni_stage).as_posix()
            zf.write(so, arcname=rel, compress_type=zipfile.ZIP_STORED)

    run(["zipalign", "-f", "-p", "4", unsigned_apk, aligned_apk])
    run([
        "apksigner", "sign",
        "--ks", KEYSTORE,
        "--ks-key-alias", "hypercast",
        "--ks-pass", "pass:hypercast2026",
        "--key-pass", "pass:hypercast2026",
        "--out", out_apk,
        aligned_apk,
    ])
    run(["apksigner", "verify", "--verbose", out_apk])
    web_apk = WEB_DL_DIR / APK_NAME
    shutil.copy2(out_apk, web_apk)
    print(f"BUILT_APK_OK: {out_apk} ({round(out_apk.stat().st_size / 1024 / 1024, 2)} MB) -> {web_apk}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
